// Only fixed commands and validated Android component names go to the Portal.
export const APP = "ai.portal.heymuse";
const MUSE = "com.facebook.aura";
export const MUSE_VERSION = "21.0.0.12.138";
// Standalone ARM64 APK verified with apksigner. Never trust a filename or package name alone.
const MUSE_SIZE = 66170191;
const MUSE_SHA = "83d119f14aebab587b5340faec6a2c42785e97d088e6529eb82c0faf22420657";
export async function sha256(bytes) {
    const digest = await crypto.subtle.digest("SHA-256", bytes);
    return Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, "0")).join("");
}
export async function readMuse(file) {
    if (file?.size !== MUSE_SIZE)
        throw Error("Choose the single Muse " + MUSE_VERSION + " APK from the link above. Other versions and bundles won’t work.");
    const bytes = new Uint8Array(await file.arrayBuffer());
    if (await sha256(bytes) !== MUSE_SHA)
        throw Error("This file doesn’t match the verified Muse APK. Download a fresh copy from the link above.");
    return bytes;
}
const HOME = APP + "/.PortalHomeActivity";
const CALL = APP + "/.MuseButtons";
const STOCK = "com.facebook.alohaapps.launcher/";
const INTENT = "--user 0 -a android.intent.action.MAIN -c android.intent.category.HOME";
const LIST = "settings --user 0 get secure enabled_accessibility_services";
const GLOBAL = "settings --user 0 get secure accessibility_enabled";
const component = /^[a-zA-Z][\w.]*\/[.a-zA-Z_][\w.$]*$/;
const normalize = value => value.replace(/^([^/]+)\/\./, "$1/$1.");
const same = (a, b) => normalize(a) === normalize(b);
const lines = out => out.trim().split(/\r?\n/).map(s => s.trim());
const resolveHome = async shell => lines(await shell("cmd package resolve-activity --brief " + INTENT))
    .find(s => component.test(s)) || "";
const homes = async shell => lines(await shell("cmd package query-activities --brief --components " + INTENT))
    .filter(s => component.test(s) && !s.startsWith("com.android.settings/"));
const hasApp = async (shell, pkg) => lines(await shell("pm list packages --user 0 " + pkg)).includes("package:" + pkg);

async function idle(shell) {
    const mode = await shell("dumpsys media.audio_policy | grep 'Phone state'");
    if (!/Phone state:\s*AUDIO_MODE_NORMAL\b/.test(mode))
        throw Error("The Portal may be on a call. End the call and try again when the screen is awake.");
}

export async function inspect(shell) {
    const model = (await shell("getprop ro.product.model")).trim();
    const maker = (await shell("getprop ro.product.manufacturer")).trim();
    if (!/^(meta|facebook)(\b|$)/i.test(maker) || !/portal/i.test(model) || /tv/i.test(model))
        throw Error("Select a Meta or Facebook Portal with a touchscreen. Phones and Portal TV are unsupported.");
    const sdk = Number(await shell("getprop ro.build.version.sdk"));
    const abis = (await shell("getprop ro.product.cpu.abilist")).trim().split(",");
    if (!Number.isInteger(sdk) || sdk < 29 || !abis.includes("arm64-v8a"))
        throw Error("This build needs Android 10 or newer and 64-bit ARM support. This Portal cannot run it.");
    if ((await shell("am get-current-user")).trim() !== "0")
        throw Error("Switch to the Portal owner profile before connecting.");
    const choices = await homes(shell);
    const stock = choices.find(c => c.startsWith(STOCK));
    if (!stock) throw Error("Could not verify the original Portal launcher. No changes were made.");
    const current = await resolveHome(shell);
    const installed = await hasApp(shell, APP);
    const muse = await hasApp(shell, MUSE);
    return { model: model.replace(/^Portal(?=[A-Z])/,"Portal "), sdk, installed, muse, current, stock, active: same(current, HOME),
        canSetHome: choices.some(c => same(c, current)) };
}

async function changeHome(shell, target) {
    if (!component.test(target) || !(await homes(shell)).some(c => same(c, target)))
        throw Error("That Home screen is unavailable. Reconnect to check your launchers.");
    await shell("cmd package set-home-activity --user 0 '" + target + "'");
    if (!same(await resolveHome(shell), target))
        throw Error("Android did not confirm the new default. Reconnect to check which Home screen is selected.");
}

export async function restore(shell, target) {
    const device = await inspect(shell);
    if (!device.active) throw Error("Muse Dashboard is no longer the default Home screen.");
    await idle(shell);
    await changeHome(shell, target);
    await shell("am start -W " + INTENT);
}

async function enableVoice(shell) {
    const original = (await shell(LIST)).trim();
    const entries = original === "null" || original === "" ? [] : original.split(":");
    if (!entries.every(s => component.test(s)))
        throw Error("Could not safely read the accessibility services. Use Call setup on the Portal.");
    const enabled = (await shell(GLOBAL)).trim();
    const other = entries.filter(s => !same(s, CALL));
    if (enabled !== "1" && other.length)
        throw Error("Accessibility is off for other saved services. Enable Hey Muse call button in Android Accessibility settings.");
    if (!entries.some(s => same(s, CALL))) {
        if ((await shell(LIST)).trim() !== original)
            throw Error("Accessibility settings changed. Reconnect and try again.");
        const next = [...entries, CALL].join(":");
        await shell("settings --user 0 put secure enabled_accessibility_services '" + next + "'");
    }
    if (enabled !== "1") await shell("settings --user 0 put secure accessibility_enabled 1");
    const actual = (await shell(LIST)).trim().split(":");
    if (![...entries, CALL].every(e => actual.some(s => same(s, e))) || (await shell(GLOBAL)).trim() !== "1")
        throw Error("Check Android Accessibility settings on the Portal and enable Hey Muse call button.");
}

function installError(text, muse) {
    if (muse && /ALREADY_EXISTS|UPDATE_INCOMPATIBLE|VERSION_DOWNGRADE/.test(text))
        return "Muse is already on this Portal. Reconnect to check it. Your copy was kept.";
    if (muse && /SIGNATURE/i.test(text)) return "Android could not verify the signature of the Muse app.";
    if (/UPDATE_INCOMPATIBLE|SIGNATURE|signatures do not match/i.test(text))
        return "A different signing key was used for the installed dashboard. Use an update from its original publisher. Your existing app and data were kept.";
    if (/VERSION_DOWNGRADE/.test(text)) return "A newer dashboard is already installed. Use a newer installer.";
    if (/INSUFFICIENT_STORAGE|No space left/i.test(text)) return "Free up some storage on the Portal and try again.";
    if (/USER_RESTRICTED|INSTALL_CANCELED/.test(text)) return "Installation was blocked. Check the Portal for an approval prompt.";
    return "Android could not install " + (muse ? "Muse" : "the dashboard") + ". " + (text.match(/INSTALL_[A-Z_]+/)?.[0] || "Check the USB connection and try again.");
}

async function transfer({shell, push}, apk, pkg, report) {
    const muse = pkg === MUSE;
    const name = muse ? "Muse" : "Dashboard";
    if (muse && await sha256(apk) !== MUSE_SHA) throw Error("Muse file verification failed. Choose the supported APK.");
    await idle(shell);
    const path = "/data/local/tmp/muse-dashboard-" + crypto.randomUUID() + ".apk";
    let result;
    try {
        await push(path, apk, percent => report("Transferring " + name, percent));
        report("Installing " + name);
        if (muse && (await shell("sha256sum " + path)).trim().split(/\s+/)[0] !== MUSE_SHA)
            throw Error("Muse did not transfer correctly. Check the cable and try again.");
        await idle(shell);
        // Android's uppercase -R forbids replacement even if Muse appeared mid-transfer.
        result = await shell((muse ? "pm install -R --user 0 --pkg com.facebook.aura " : "pm install -r --user 0 ") + path, true);
    } finally {
        await shell("rm -f " + path).catch(() => {});
    }
    if (!/^Success\s*$/m.test(result)) throw Error(installError(result, muse));
    if (!(await hasApp(shell, pkg))) throw Error("Android did not confirm installation of " + name + ". Reconnect to check.");
}

export async function openMuse(shell) {
    await idle(shell);
    const result = await shell("am start -W --user 0 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -p " + MUSE, true);
    if (!/Status: ok/.test(result)) throw Error("Open Muse from Apps on your Portal to sign in.");
}

// The supplied transport is bound to a single USB selection, never the first device on the computer.
export async function install(link, apk, options, report) {
    const {shell} = link;
    if (!apk && !options.muse) throw Error("Choose a Muse APK before installing.");
    const device = await inspect(shell);
    if (options.home && !device.active && (!device.canSetHome || !same(device.current, options.previous)))
        throw Error("The Home selection changed. Reconnect before making it the default.");
    if (options.voice && !device.muse && !options.muse) throw Error("Add the official Muse app first, or leave voice setup off.");
    if (options.muse) {
        if (device.muse) throw Error("Muse is already installed. Reconnect to continue with your existing copy.");
        await transfer(link, options.muse, MUSE, report);
        if (!apk) return {active:device.active, voice:false, warnings:[]};
    }
    try {
        await transfer(link, apk, APP, report);
    } catch (error) {
        if (options.muse) throw Error("Muse was installed. " + error.message);
        throw error;
    }
    report("Checking the launcher");
    const open = await shell("am start -W --user 0 -n " + HOME + " --ez show_card_home true", true);
    if (!/Status: ok/.test(open) || !open.includes(APP))
        throw Error("Dashboard installed, but it could not open. Home and accessibility settings were left alone.");
    const warnings = [];
    let active = same(await resolveHome(shell), HOME);
    if (options.home && !active) {
        report("Setting up Home");
        try {
            const current = await resolveHome(shell);
            // Installing a new launcher can make Android show its chooser.
            if (current && !same(current, device.current) && !current.startsWith("android/"))
                throw Error("Another launcher became active. Reconnect to review your Home choice.");
            await changeHome(shell, HOME);
            active = true;
        } catch (e) { warnings.push(e.message); }
    }
    let voice = false;
    if (options.voice) {
        report("Preparing Hey Muse");
        try {
            await enableVoice(shell);
            const wake = await shell("am start -W --user 0 -n " + APP + "/.MainActivity --ez open_wake true");
            if (!wake.includes("Status: ok")) throw Error("Open Launcher settings → Hey Muse on the Portal.");
            voice = true;
        } catch (e) { warnings.push(e.message); }
    }
    return {active, voice, warnings};
}
