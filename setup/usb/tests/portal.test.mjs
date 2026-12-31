import test from "node:test";
import assert from "node:assert/strict";
import {fake,stock,home,call,defaults} from "./fake.mjs";
import {inspect,install,restore,readMuse,openMuse} from "../portal.mjs";
import {adapt} from "../transport.mjs";
const go=(link,options={})=>install(link,new Uint8Array(100),{previous:stock,...options},()=>{});
const writes=state=>state.commands.filter(c=>/pm install|set-home-activity| put secure |am start/.test(c));
test("wrong Muse APK or an existing install stops setup before either transfer",async()=>{
    await assert.rejects(readMuse(new Blob(["unexpected"])),/single Muse/);
    await assert.rejects(readMuse({size:66170191,arrayBuffer:async()=>new ArrayBuffer(100)}),/doesn’t match/);
    for(const muse of [true,false]){
        const link=fake({muse});
        await assert.rejects(go(link,{muse:new Uint8Array(100)}),muse ? /already installed/ : /verification failed/);
        assert.equal(link.state.transferred,undefined);
        assert.deepEqual(writes(link.state),[]);
    }
});
test("opening Muse for sign-in stops if a call begins",async()=>{
    const link=fake({mode:"IN_COMMUNICATION"});
    await assert.rejects(openMuse(link.shell),/call/);
    assert.deepEqual(writes(link.state),[]);
});
test("only touchscreen Portal owner sessions with stock Home and ARM64 Android 10+ qualify",async()=>{
    for(const bad of [{sdk:28},{arch:"armeabi-v7a"},{owner:"10"},{model:"Portal TV"},{model:"Pixel"},{maker:"Other"},{stock:""}]){
        const link=fake(bad);
        await assert.rejects(go(link));
        assert.equal(link.state.transferred,undefined);
        assert.deepEqual(writes(link.state),[]);
    }
});
test("checking a Portal makes no changes, including on calls",async()=>{
    const link=fake({mode:"IN_COMMUNICATION"});
    assert.equal((await inspect(link.shell)).model,"Portal Mini");
    await assert.rejects(go(link),/call/);
    assert.deepEqual(writes(link.state),[]);
});
test("install only leaves default Home and permissions alone",async()=>{
    const link=fake({muse:false});
    const result=await go(link);
    assert.equal(result.active,false);
    assert.equal(result.voice,false);
    assert.equal(link.state.home,stock);
    assert.equal(link.state.transferred,100);
    assert.equal(writes(link.state).length,2);
    await assert.rejects(go(link,{voice:true}),/official Muse/);
});
test("home and voice are optional, existing accessibility entries survive updates, restore keeps app",async()=>{
    const link=fake();
    const result=await go(link,{home:true,voice:true});
    assert.deepEqual(result,{active:true,voice:true,warnings:[]});
    assert.equal(link.state.home,home);
    assert.equal(link.state.services,defaults+":"+call);
    await go(link,{home:true,voice:true});
    assert.equal(link.state.services,defaults+":"+call);
    assert(!link.state.commands.some(c=>/grant|uninstall|pm clear|tcpip/.test(c)));
    await restore(link.shell,stock);
    assert.equal(link.state.home,stock);
    assert(link.state.installed);
});
test("expanded service names and unsafe or disabled service lists",async()=>{
    for (const services of ["ai.portal.heymuse/ai.portal.heymuse.MuseButtons","malformed'value",defaults]){
        const link=fake({services,enabled:services===defaults?"0":"1"});
        const result=await go(link,{voice:true});
        assert.equal(link.state.services,services);
        assert.equal(result.voice,services.startsWith("ai.portal"));
        assert(!link.state.commands.some(c=>c.includes(" put secure ")));
    }
    const fresh=fake({services:"null",enabled:"0"});
    assert.equal((await go(fresh,{voice:true})).voice,true);
    assert.equal(fresh.state.services,call);
    assert.equal(fresh.state.enabled,"1");
});
test("disconnect, incompatible signature, downgrade or launch failure never change Home",async()=>{
    for(const problem of [{unplug:true},{failure:"Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]"},
        {failure:"Failure [INSTALL_FAILED_VERSION_DOWNGRADE]"},{launch:"Error starting"}]){
        const link=fake(problem);
        await assert.rejects(go(link,{home:true,voice:true}));
        assert.equal(link.state.home,stock);
        assert.equal(link.state.services,defaults);
        assert(link.state.commands.some(c=>c.startsWith("rm -f /data/local/tmp/muse-dashboard-")));
        assert(!link.state.commands.some(c=>c.includes("uninstall")));
    }
});
test("Home changes are verified, with recovery offered only for real launchers",async()=>{
    const link=fake({blockHome:true});
    assert.equal((await go(link,{home:true})).warnings.length,1);
    await assert.rejects(go(link,{home:true,previous:home}));
    link.state.home=home;
    await assert.rejects(restore(link.shell,"bad/; echo"));
});
test("browser adapter streams a multi-chunk APK without losing bytes",async()=>{
    let disposed=false;
    const apk=new Uint8Array(190001).map((_,i)=>i%251);
    const adapter=adapt({subprocess:{shellProtocol:{}},sync:async()=>({
        write:async({file})=>assert.deepEqual(new Uint8Array(await new Response(file).arrayBuffer()),apk),
        dispose:async()=>{disposed=true;}
    })});
    let percent;
    await adapter.push("/example",apk,p=>percent=p);
    assert.equal(percent,100);
    assert(disposed);
});
