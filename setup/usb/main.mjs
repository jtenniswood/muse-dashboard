import {connect} from "./transport.mjs";
import {inspect,install,restore} from "./portal.mjs";
const $ = id => document.getElementById(id);
let generation = 0, usb, device, timer;
function screen(id,step,warning="") {
    document.querySelectorAll("section").forEach(el=>el.hidden = el.id !== id);
    document.querySelectorAll("nav span").forEach((el,i)=>el.classList.toggle("on",i <= step));
    $("notice").textContent = warning;
    $("notice").hidden = !warning;
    $("help").hidden = !["start","options"].includes(id);
    $("help").open = false;
    const title=$(id).querySelector("h1");
    title.tabIndex=-1;
    title.focus({preventScroll:true});
}
function wait(title, message, authorizing=false) {
    $("status").textContent=title;
    $("instruction").textContent=message;
    $("cancel").hidden=!authorizing;
    document.querySelector("progress").removeAttribute("value");
    screen("wait",authorizing ? 0 : 1);
}
function report(title,percent) {
    const progress=document.querySelector("progress");
    $("status").textContent=title;
    if (percent === undefined) progress.removeAttribute("value");
    else progress.value=percent;
}
function end(message="") {
    clearTimeout(timer);
    generation++;
    const last=usb;
    usb=undefined;
    last?.close();
    screen(message ? "start":"closed",message ? 0:2,message);
}
function cancel() { location.reload(); }
$("again").onclick = $("cancel").onclick = cancel;
document.querySelectorAll(".disconnect").forEach(el=>el.onclick=()=>end());
window.addEventListener("pagehide",()=>{ generation++; usb?.close(); });
$("connect").onclick = async () => {
    const id=++generation;
    const drop = () => {
        if (generation===id) end("USB disconnected. Reconnect to check the Portal and retry.");
    };
    try {
        const link=await connect(()=>{
            wait("Check your Portal","Approve USB debugging on the Portal. You can leave “Always allow” off.",true);
            timer=setTimeout(()=>{ $("instruction").textContent="Still waiting? Unplug, check ADB in Portal settings, then cancel and reconnect."; },30000);
        },drop);
        if (id!==generation) { await link.close(); return; }
        clearTimeout(timer);
        usb=link;
        wait("Checking your Portal","Reading the model, installed apps and Home screen.",true);
        device=await inspect(usb.shell);
        if (id!==generation) return;
        $("device").textContent=device.model;
        $("detected").textContent=(device.installed ? "Dashboard installed" : "Ready for setup") +
            " · " + (device.muse ? "Muse app found" : "Muse app not found");
        $("home").checked=device.active || (!device.installed && device.canSetHome);
        $("home").disabled=device.active || !device.canSetHome;
        $("homeHint").textContent=device.active ? "Already your Home screen." : device.canSetHome ?
            "Opens when you press Home. Use this installer to switch back." : "Choose your Home app on the Portal after installation.";
        $("voice").checked=false;
        $("voice").disabled=!device.muse;
        $("voiceHint").textContent=device.muse ?
            "Enable the Hey Muse accessibility service. It can read the Muse window and press its call button. You choose when to start listening on the Portal." :
            "The dashboard works independently. Add the official Muse app on the Portal and sign in before setting up voice calls.";
        $("install").textContent=device.installed ? "Update dashboard" : "Install dashboard";
        $("restore").hidden=!device.active;
        screen("options",1);
    } catch(e) { if(id===generation) end(e.message || "Connection failed. Reconnect the USB cable."); }
};
async function unpack() {
    const data=$("apk").textContent;
    const bytes=new Uint8Array(Math.floor(data.length*3/4));
    let offset=0;
    for(let start=0;start<data.length;start+=262144) {
        const part=atob(data.slice(start,start+262144));
        for(let i=0;i<part.length;i++) bytes[offset++]=part.charCodeAt(i);
    }
    const apk=bytes.subarray(0,offset);
    const digest=await crypto.subtle.digest("SHA-256",apk);
    const sha=Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,"0")).join("");
    if (sha!==APK_HASH) throw Error("The installer download is incomplete or damaged. Download it again.");
    return apk;
}
$("install").onclick=async()=>{
    const id=generation;
    wait("Checking the app","Keep the Portal awake and connected until installation finishes.");
    try {
        const apk=await unpack();
        if (generation!==id) return;
        const result=await install(usb, apk, {home:$("home").checked,voice:$("voice").checked,previous:device.current}, report);
        if (generation!==id) return;
        $("result").textContent=device.installed ? "Dashboard updated" : "Dashboard installed";
        $("summary").textContent=result.active ? "Muse Dashboard is your Home screen." : "Press Home to return to your usual launcher. Look for Hey Muse Helper in Apps.";
        $("wake").textContent=result.voice ? "On the Portal, tap Start listening if it’s off and allow microphone access when prompted. Sign in to the official Muse app to make voice calls." :
            !device.muse ? "Voice calls need the official Muse app on the Portal." :
            $("voice").checked ? "Finish voice setup in Launcher settings → Hey Muse." : "Your voice settings are unchanged.";
        $("undo").hidden=!result.active || device.active;
        screen("done",2,result.warnings.join("\n"));
    } catch(e) { if(generation===id) end(e.message || "Installation interrupted. Reconnect to retry."); }
};
async function switchBack(target) {
    if (!confirm("Switch your default Home screen back? This leaves Muse Dashboard installed and does not change voice settings.")) return;
    const id=generation;
    wait("Restoring Home","Keep the cable connected.");
    try { await restore(usb.shell,target); if(id===generation) screen("restored",2); }
    catch(e) { if(id===generation) end(e.message); }
}
$("restore").onclick=()=>switchBack(device.stock);
$("undo").onclick=()=>switchBack(device.current);
$("qr").onclick=()=>{
    const bytes=Uint8Array.from(atob($("qrData").textContent),ch=>ch.charCodeAt(0));
    const url=URL.createObjectURL(new Blob([bytes],{type:"text/html"}));
    window.open(url,"_blank","noopener,noreferrer");
    setTimeout(()=>URL.revokeObjectURL(url),60000);
};
if (!navigator.usb || !isSecureContext) {
    screen("start",0,"Open this file in desktop Chrome or Edge to use USB. Safari and Firefox cannot connect to the Portal here.");
    $("connect").disabled=true;
}
