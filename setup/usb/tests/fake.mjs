import {APP,sha256} from "../portal.mjs";
export const stock = "com.facebook.alohaapps.launcher/com.facebook.aloha.app.home.touch.HomeActivity";
export const home = APP + "/.PortalHomeActivity";
export const call = APP + "/.MuseButtons";
export const defaults = "com.facebook.aloha/.Touch:com.facebook.aloha/.Keys";
export function fake(overrides={}) {
    const state={model:"PortalMini",sdk:29,arch:"arm64-v8a,armeabi-v7a",maker:"Facebook",owner:"0",
        stock,home:stock,muse:true,installed:false,services:defaults,enabled:"1",
        mode:"NORMAL",commands:[],...overrides};
    let staged;
    async function shell(cmd) {
        state.commands.push(cmd);
        if (cmd.startsWith("getprop ")) return ({
            "ro.product.model":state.model,"ro.product.manufacturer":state.maker,
            "ro.product.cpu.abilist":state.arch,"ro.build.version.sdk":String(state.sdk)
        })[cmd.slice(8)];
        if (cmd==="am get-current-user") return state.owner;
        if (cmd.startsWith("cmd package query-activities")) return [state.stock,state.installed?home:"","com.android.settings/.FallbackHome"].join("\n");
        if (cmd.startsWith("cmd package resolve-activity")) return state.home;
        if (cmd.startsWith("pm list packages --user 0 ")) {
            const pkg=cmd.split(" ").at(-1);
            return (pkg===APP?state.installed:state.muse)?"package:"+pkg:"";
        }
        if (cmd.startsWith("dumpsys media.audio_policy")) return "Phone state: AUDIO_MODE_"+state.mode;
        if (cmd.startsWith("sha256sum ")) return (state.corrupt ? "bad" : await sha256(staged))+"  "+cmd.slice(10);
        if (cmd.startsWith("pm install -R --user 0 --pkg com.facebook.aura ")) {
            if (state.muse || state.race) return "Failure [INSTALL_FAILED_ALREADY_EXISTS]";
            state.muse=true;
            return "Success";
        }
        if (cmd.startsWith("pm install -r --user 0 ")) {
            if (state.failure) return state.failure;
            state.installed=true;
            return "Success";
        }
        if (cmd.startsWith("rm -f /data/local/tmp/muse-dashboard-")) { staged=undefined; return ""; }
        if (cmd.startsWith("am start -W")) return state.launch || "Status: ok\nActivity: "+home;
        if (cmd.startsWith("cmd package set-home-activity --user 0 ")) {
            if (!state.blockHome) state.home=cmd.split("'")[1];
            return "Success";
        }
        if (cmd==="settings --user 0 get secure enabled_accessibility_services") return state.services;
        if (cmd==="settings --user 0 get secure accessibility_enabled") return state.enabled;
        if (cmd.startsWith("settings --user 0 put secure enabled_accessibility_services ")) {
            state.services=cmd.split("'")[1]; return "";
        }
        if (cmd==="settings --user 0 put secure accessibility_enabled 1") { state.enabled="1"; return ""; }
        throw Error("Unexpected command "+cmd);
    }
    async function push(path, bytes, report) {
        if (state.unplug) throw Error("Cable disconnected");
        staged=bytes;
        state.transferred=bytes.length;
        report(100);
    }
    return {state,shell,push,close:async()=>{}};
}
