import {Adb, AdbDaemonTransport} from "@yume-chan/adb";
import {AdbDaemonWebUsbDeviceManager} from "@yume-chan/adb-daemon-webusb";

// Only keep a debugging key in memory for this page. Do not share browser credential stores.
const credentials = {
    key: undefined,
    *iterateKeys() { if (this.key) yield this.key; },
    async generateKey() {
        const pair = await crypto.subtle.generateKey({
            name:"RSASSA-PKCS1-v1_5", modulusLength:2048,
            publicExponent:new Uint8Array([1,0,1]), hash:"SHA-256"
        }, true, ["sign","verify"]);
        const buffer = new Uint8Array(await crypto.subtle.exportKey("pkcs8",pair.privateKey));
        return this.key = {name:"Muse Dashboard USB setup",buffer};
    }
};

export function adapt(adb) {
    const service = adb.subprocess.shellProtocol;
    if (!service) throw Error("This Portal does not support the required ADB shell. Check its Android version.");
    return {
        async shell(command, allowFailure = false) {
            const {stdout, stderr, exitCode} = await service.spawnWaitText([command]);
            if (exitCode !== 0 && !allowFailure) throw Error("The Portal could not complete this step. Keep it awake, then reconnect.");
            return (allowFailure ? stdout + "\n" + stderr : stdout).trim();
        },
        async push(filename, apk, progress) {
            const sync = await adb.sync();
            let offset = 0;
            try {
                const file = new ReadableStream({
                    pull(controller) {
                        const chunk = apk.subarray(offset,offset + 65536);
                        offset += chunk.length;
                        controller.enqueue(chunk);
                        progress(Math.floor(offset * 100 / apk.length));
                        if (offset === apk.length) controller.close();
                    }
                });
                await sync.write({filename,file,permission:0o644});
            } finally { await sync.dispose(); }
        }
    };
}

export async function connect(approve, disconnected) {
    const manager = AdbDaemonWebUsbDeviceManager.BROWSER;
    if (!manager) throw Error("Open this file directly in desktop Chrome or Edge to connect by USB.");
    const device = await manager.requestDevice();
    if (!device) throw Error("No device selected. Keep the Portal awake, check USB debugging and use a cable that transfers data.");
    approve();
    let adb;
    const close = async () => {
        try { await adb?.close(); } catch {}
        try { await device.raw.close(); } catch {}
    };
    try {
        const connection = await device.connect();
        adb = new Adb(await AdbDaemonTransport.authenticate({serial:device.serial, connection, credentialStore:credentials}));
        adb.disconnected.then(disconnected,disconnected);
        return {...adapt(adb), close};
    } catch (e) {
        await close();
        throw Error("Could not connect. Close other USB tools or Android Studio, reconnect the cable and accept USB debugging on the Portal. If ADB is already running, stop it first.");
    }
}
