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
