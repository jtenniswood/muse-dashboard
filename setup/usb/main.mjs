import {connect} from "./transport.mjs";
import {inspect,install,restore,openMuse,readMuse,MUSE_VERSION,sha256} from "./portal.mjs";
const $ = id => document.getElementById(id);
let generation = 0, usb, device, timer, muse;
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
    muse=undefined;
    const last=usb;
    usb=undefined;
    last?.close();
    screen(message ? "start":"closed",message ? 0:2,message);
}
function cancel() { location.reload(); }
$("again").onclick = $("cancel").onclick = cancel;
document.querySelectorAll(".disconnect").forEach(el=>el.onclick=()=>end());
window.addEventListener("pagehide",()=>{ generation++; usb?.close(); });
$("download").href="https://apkpure.net/muse-from-meta/com.facebook.aura/download/"+MUSE_VERSION;
$("download").textContent="Get Muse "+MUSE_VERSION+" from APKPure ↗";
function showFile(state="empty",message="") {
    const ready=state==="ready", checking=state==="checking", invalid=state==="error";
    $("museBox").hidden=device.muse;
    $("museBox").classList.toggle("ready",ready);
    $("museTitle").textContent=ready ? "Muse "+MUSE_VERSION+" verified" : "Add Muse for voice calls";
    $("getMuse").hidden=ready;
    $("pick").disabled=checking;
    $("clearFile").hidden=!ready && !invalid;
    $("onlyMuse").hidden=!ready;
    $("fileStatus").classList.toggle("error",invalid);
    $("fileStatus").textContent=message;
    $("voiceOption").hidden=$("voice").disabled=!device.muse && !ready;
    $("voice").checked=false;
    $("install").disabled=checking || invalid;
    $("install").textContent=ready ? (device.installed ? "Install Muse & update Dashboard" : "Install both apps") :
        device.installed ? "Update dashboard" : "Install dashboard";
    $("scope").textContent=device.muse ? "Your existing Muse app will stay as it is." :
        ready ? "Only the combined install applies the Dashboard options above." :
        "You can skip Muse and add it later. Dashboard works on its own.";
}
$("pick").onclick=()=>$("file").click();
$("clearFile").onclick=()=>{ muse=undefined; showFile(); };
async function chooseFile(files) {
    const id=generation;
    const file=files.length===1 ? files[0] : null;
    $("file").value="";
    showFile("checking","Checking your file on this computer…");
    try {
        const data=await readMuse(file);
        if (id!==generation) return;
        muse=data;
        showFile("ready","Ready to install. Sign in on the Portal after setup.");
    } catch(e) {
        if(id===generation) showFile("error", e instanceof DOMException ? "Couldn’t read this file. Try downloading it again." : e.message);
    }
}
$("file").onchange=()=>chooseFile($("file").files);
// Don't let a misplaced file drop navigate away from an active USB connection.
window.ondragover=window.ondrop=e=>e.preventDefault();
const canDrop=()=>!$("options").hidden && !$("museBox").hidden && !$("pick").disabled && !muse;
$("museBox").ondragover=()=>{ if(canDrop()) $("museBox").classList.add("drag"); };
$("museBox").ondragleave=()=>$("museBox").classList.remove("drag");
$("museBox").ondrop=e=>{
    $("museBox").classList.remove("drag");
    if(canDrop()) chooseFile(e.dataTransfer.files);
};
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
        showFile();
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
    if (await sha256(apk)!==APK_HASH) throw Error("The installer download is incomplete or damaged. Download it again.");
    return apk;
}
$("install").onclick=()=>run(false);
$("onlyMuse").onclick=()=>run(true);
async function run(onlyMuse) {
    const id=generation;
    const addedMuse=!!muse;
    const home=!onlyMuse && $("home").checked, voice=!onlyMuse && $("voice").checked;
    wait("Checking the app","Keep the Portal awake and connected until installation finishes.");
    try {
        const apk=onlyMuse ? null : await unpack();
        if (generation!==id) return;
        const result=await install(usb, apk, {home,voice,muse,previous:device.current}, report);
        if (generation!==id) return;
        muse=undefined;
        $("result").textContent=onlyMuse ? "Muse installed" : addedMuse ? "Muse and Dashboard ready" :
            device.installed ? "Dashboard updated" : "Dashboard installed";
        $("summary").textContent=onlyMuse ? "Your Home screen and voice settings are unchanged." :
            result.active ? "Muse Dashboard is your Home screen." : "Press Home to return to your usual launcher. Look for Hey Muse Helper in Apps.";
        $("pair").hidden=onlyMuse;
        $("openMuse").hidden=!addedMuse;
        $("wake").textContent=result.voice ? "On the Portal, tap Start listening if it’s off and allow microphone access when prompted. Sign in to the official Muse app to make voice calls." :
            addedMuse ? "Open Muse and sign in directly on your Portal." :
            !device.muse ? "Voice calls need the official Muse app on the Portal." :
            voice ? "Finish voice setup in Launcher settings → Hey Muse." : "Your voice settings are unchanged.";
        $("undo").hidden=onlyMuse || !result.active || device.active;
        screen("done",2,result.warnings.join("\n"));
    } catch(e) { if(generation===id) end(e.message || "Installation interrupted. Reconnect to retry."); }
}
$("openMuse").onclick=async()=>{
    const id=generation;
    $("openMuse").disabled=true;
    try {
        await openMuse(usb.shell);
        if (id===generation) $("openMuse").hidden=true;
    } catch(e) {
        if (id===generation) $("wake").textContent=e.message;
    } finally { $("openMuse").disabled=false; }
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
