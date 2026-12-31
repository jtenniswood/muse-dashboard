import {build} from "esbuild";
import {readFile, writeFile, mkdir} from "node:fs/promises";
import {createHash} from "node:crypto";
import {execFileSync} from "node:child_process";
import {resolve} from "node:path";
import {fileURLToPath} from "node:url";

const apkPath = process.argv[2] && resolve(process.argv[2]);
if (!apkPath) throw Error("Pass the signed dashboard APK to npm run build -- <apk>");
process.chdir(fileURLToPath(new URL(".", import.meta.url)));
const apk = await readFile(apkPath);
const manifest = await readFile("../../AndroidManifest.xml", "utf8");
const version = manifest.match(/versionName="([\d.]+)"/)[1];
const tool = name => process.env.BUILD_TOOLS ? resolve(process.env.BUILD_TOOLS, name) : name;
execFileSync(tool("apksigner"), ["verify", apkPath]);
const meta = execFileSync(tool("aapt2"), ["dump","badging",apkPath], {encoding:"utf8"});
if (!meta.startsWith("package: name='ai.portal.heymuse'") || !meta.includes("versionName='" + version + "'") ||
    meta.includes("application-debuggable")) throw Error("Expected the matching non-debuggable Muse Dashboard APK");
const sha = createHash("sha256").update(apk).digest("hex");
const result = await build({entryPoints:["main.mjs"], write:false, bundle:true, format:"iife",
    target:"chrome120", minify:true, metafile:true, define:{APK_HASH:JSON.stringify(sha)}});
const packages = new Set(Object.keys(result.metafile.inputs).map(path => path.match(/^node_modules\/((?:@[^/]+\/)?[^/]+)/)?.[1]).filter(Boolean));
let notices = "";
for (const name of [...packages].sort()) {
    notices += name + "\n" + await readFile("node_modules/"+name+"/LICENSE","utf8") + "\n";
}
const html = (await readFile("index.html","utf8"))
    .replaceAll("{{VERSION}}", version)
    .replace("{{NOTICES}}", () => notices.replaceAll("&","&amp;").replaceAll("<","&lt;"))
    .replace("{{JS}}", () => result.outputFiles[0].text.replace(/<\/script/gi, "<\\/script"))
    .replace("{{QR}}", (await readFile("../Muse-Pairing-QR.html")).toString("base64"))
    .replace("{{APK}}", apk.toString("base64"));
await mkdir("dist",{recursive:true});
const path = "dist/Muse-Dashboard-USB-" + version + ".html";
await writeFile(path,html);
console.log(path, createHash("sha256").update(html).digest("hex"));
