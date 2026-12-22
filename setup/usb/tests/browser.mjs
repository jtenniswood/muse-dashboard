// Run against the real packaged HTML. Only the USB transport is replaced for
// installation, so this never claims a USB device or changes Android settings.
import assert from "node:assert/strict";
import {chromium} from "playwright";
import {build} from "esbuild";
import {readFile,writeFile,mkdir} from "node:fs/promises";
import {resolve} from "node:path";
import {pathToFileURL} from "node:url";
import {createHash} from "node:crypto";

const path=resolve(process.argv[2]);
const b=await chromium.launch({channel:"chrome",headless:true});
try {
    const p=await b.newPage({viewport:{width:1220,height:840}});
    p.setDefaultTimeout(8000);
    const errors=[];
    p.on("pageerror",e=>errors.push(e.message));
    await mkdir("build",{recursive:true});
    await p.goto(pathToFileURL(path).href);
    assert(await p.evaluate(()=>window.isSecureContext && !!navigator.usb));
    await p.screenshot({path:"build/connect.png",fullPage:true});
    await p.evaluate(()=>{navigator.usb.requestDevice=async()=>{throw new DOMException("Cancelled","NotFoundError")};});
    await p.click("#connect");
    assert.match(await p.innerText("#notice"),/No device selected/);
    const html=await readFile(path,"utf8");
    const bytes=Buffer.from(html.match(/id="apk"[^>]*>([^<]+)</)[1],"base64");
    const sha=createHash("sha256").update(bytes).digest("hex");
    assert(html.includes(sha));
    const result=await build({entryPoints:["main.mjs"],write:false,bundle:true,format:"iife",
        define:{APK_HASH:JSON.stringify(sha)},plugins:[{name:"fake-transport",setup(builder){
            builder.onLoad({filter:/transport\.mjs$/},()=>({contents:`
                import {fake} from "./tests/fake.mjs";
                export async function connect(approve,drop) {
                    approve();
                    const device=fake(window.problem);
                    window.sim=device.state;
                    window.drop=drop;
                    return device;
                }`,resolveDir:process.cwd()}));
        }}]});
    const fixture=html.replace(/<script>[\s\S]*?<\/script>/,()=>"<script>"+result.outputFiles[0].text+"</script>");
    await writeFile("build/test.html",fixture);
    await p.goto(pathToFileURL(resolve("build/test.html")).href);
    await p.click("#connect");
    await p.waitForSelector("#options");
    assert(await p.isHidden("#museBox"));
    assert.equal(await p.isChecked("#voice"),false);
    await p.check("#voice");
    await p.screenshot({path:"build/options.png",fullPage:true});
    await p.click("#install");
    await p.waitForSelector("#done");
    assert.equal(await p.evaluate(()=>window.sim.transferred),bytes.length);
    await p.screenshot({path:"build/finish.png",fullPage:true});
    await p.click("#done summary");
    const popup=p.waitForEvent("popup");
    await p.click("#qr");
    const qr=await popup;
    await qr.waitForSelector("input");
    await qr.close();
    p.once("dialog",dialog=>dialog.accept());
    await p.click("#undo");
    await p.waitForSelector("#restored");
    await p.click("#restored .disconnect");
    await p.waitForSelector("#closed");
    async function fresh(overrides={}) {
        await p.reload();
        await p.evaluate(options=>{window.problem={muse:false,...options};},overrides);
        await p.click("#connect");
        await p.waitForSelector("#pick");
    }
    await fresh();
    assert(await p.isHidden("#voiceOption"));
    await p.screenshot({path:"build/add-muse.png",fullPage:true});
    await p.setInputFiles("#file",{name:"Muse.apk",mimeType:"application/octet-stream",buffer:Buffer.from("wrong")});
    await p.waitForSelector("#fileStatus.error");
    assert(await p.isDisabled("#install"));
    await p.click("#clearFile");
    assert(await p.isEnabled("#install"));
    if (process.argv[3]) {
        const choose=async()=>{
            await p.setInputFiles("#file",resolve(process.argv[3]));
            await p.waitForSelector("#onlyMuse");
        };
        await choose();
        await p.check("#voice");
        await p.screenshot({path:"build/verified.png",fullPage:true});
        await p.click("#onlyMuse");
        await p.waitForSelector("#openMuse");
        assert(await p.isHidden("#pair"));
        assert(await p.evaluate(()=>window.sim.muse && !window.sim.installed &&
            !window.sim.commands.some(cmd=>/put secure|set-home|am start|pm install -r/.test(cmd))));
        await p.click("#openMuse");
        await p.waitForSelector("#openMuse",{state:"hidden"});
        assert(await p.evaluate(()=>window.sim.commands.at(-1).endsWith("-p com.facebook.aura")));
        await fresh();
        await p.evaluate(()=>{
            window.drag=new DataTransfer();
            const input=document.getElementById("file");
            input.addEventListener("change",()=>window.drag.items.add(input.files[0]),{capture:true,once:true});
        });
        await choose();
        await p.click("#clearFile");
        await p.evaluate(()=>document.getElementById("museBox").dispatchEvent(new DragEvent("drop",{dataTransfer:window.drag})));
        await p.waitForSelector("#onlyMuse");
        await p.check("#voice");
        await p.click("#install");
        await p.waitForSelector("#done");
        assert(await p.evaluate(()=>window.sim.muse && window.sim.installed &&
            window.sim.home.includes("PortalHomeActivity") && window.sim.services.includes("MuseButtons")));
        for (const [problem,reason] of [[{corrupt:true},/transfer correctly/],[{race:true},/already/],
            [{failure:"Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]"},/Muse was installed/]]) {
            await fresh(problem);
            await choose();
            await p.click("#install");
            await p.waitForSelector("#notice");
            assert.match(await p.innerText("#notice"),reason);
            assert(await p.evaluate(()=>window.sim.commands.some(c=>c.startsWith("rm -f ")) &&
                !window.sim.commands.some(c=>/put secure|set-home|uninstall/.test(c))));
        }
        console.log("PASS real Muse APK with simulated USB, Muse only, sign-in, both apps, corrupt USB transfer, concurrent install and partial success");
    }
    await p.reload();
    await p.evaluate(()=>{window.problem={installed:true,failure:"Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]" };});
    await p.click("#connect");
    await p.click("#install");
    await p.waitForSelector("#notice");
    assert.match(await p.innerText("#notice"),/signing key/);
    await p.click("#connect");
    await p.waitForSelector("#options");
    await p.evaluate(()=>window.drop());
    assert.match(await p.innerText("#notice"),/USB disconnected/);
    await p.setViewportSize({width:375,height:780});
    assert(await p.evaluate(()=>document.documentElement.scrollWidth<=innerWidth));
    assert.deepEqual(errors,[]);
    console.log("PASS Chrome local file, cancel, review, APK verification and transfer, pairing helper, undo, incompatible update, disconnect, narrow layout");
} finally {
    await b.close();
}
