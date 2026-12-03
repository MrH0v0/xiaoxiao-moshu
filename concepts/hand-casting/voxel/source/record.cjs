// Offline capture of the concept canvas via Playwright. Run from this directory.
const {chromium}=require('playwright'),fs=require('node:fs'),path=require('node:path');
const {pathToFileURL}=require('node:url'),{spawn}=require('node:child_process'),{once}=require('node:events');
const assert=require('node:assert/strict');
(async()=>{
  const browser=await chromium.launch({channel:'chrome',headless:true});
  try{
    const page=await browser.newPage({viewport:{width:1300,height:850}});
    const errs=[];page.on('pageerror',e=>{errs.push(e.message);console.error(e.message)});
    page.on('console',e=>{if(e.type()==='error')console.error(e.text())});
    await page.goto(pathToFileURL(path.resolve('../preview.html')).href);
    await page.evaluate(()=>ready);
    const info=await page.evaluate(()=>[models.map(s=>s.map(a=>a.n)),gl.getError()]);
    console.log(info);assert.equal(info[1],0);
    const checkdir=process.env.CHECKDIR||'.';
    async function shot(f,t,d,png=false,subtitle=''){
      return Buffer.from(await page.evaluate(([f,t,d,png,subtitle])=>{
        frame(f,t,d);
        if(subtitle){
          ctx.save();ctx.shadowColor='#090c1a';ctx.shadowBlur=8;ctx.font='500 27px "Microsoft YaHei"';
          ctx.fillStyle='#fff';ctx.fillText(subtitle,45,57);ctx.restore();
        }
        return cv.toDataURL(png?'image/png':'image/jpeg',.97).split(',')[1];
      },[f,t,d,png,subtitle]),'base64');
    }
    if(!process.argv.includes('--record')){
      for(let f=0;f<3;f++){
        const lock=[.4,.55,.70][f],handoff=[.75,1.05,1.35][f];
        const at=[.0,lock*.33,lock*.57,lock*.79,lock,lock+.43*(handoff-lock),lock+.68*(handoff-lock),handoff,[1.4,2.42,1.45][f]];
        for(let i=0;i<at.length;i++)fs.writeFileSync(path.join(checkdir,f+'-'+i+'.jpg'),await shot(f,at[i],false));
        fs.writeFileSync(path.join(checkdir,f+'-detail.jpg'),await shot(f,lock*.56,true));
      }
      for(let f of ['1','2','0']){
        await page.click('[data-id="'+f+'"]');
        await page.waitForFunction(()=>run&&time>0);
        await page.locator('#seek').fill('200');
        assert.deepEqual(await page.evaluate(()=>[id,time,run]),[+f,.2,false]);
        await page.selectOption('#angle','1');
        assert.ok(await page.evaluate(()=>detail));
        await page.selectOption('#angle','0');
      }
      assert.equal(await page.evaluate(()=>gl.getError()),0);
      console.log('Controls OK');
    }else{
      const fps=60;
      const proc=spawn('ffmpeg',['-loglevel','error','-y','-f','image2pipe','-c:v','mjpeg','-framerate',String(fps),'-i','pipe:0','-vf','scale=in_range=full:out_range=tv:out_color_matrix=bt709','-c:v','libx264','-preset','fast','-crf','16','-pix_fmt','yuv420p','-colorspace','bt709','-movflags','+faststart','../projection.mp4'],{stdio:['pipe','ignore','inherit']});
      const done=once(proc,'close');
      try{
        let count=0;
        for(let [f,title,end,slowEnd,still] of [[0,'Excalibur',2,.79,.278],[1,'Excalibur Morgan',3,1.09,.39],[2,'Explosion',1.45,.78,.555]]){
          fs.writeFileSync('../'+['gold','morgan','staff'][f]+'.png',await shot(f,still,false,true));
          for(let [dur,speed,label] of [[end,1,'原速'],[slowEnd,.25,'¼ 速']]){
            const frames=Math.round((dur/speed+.64)*fps);
            let hold,last=-1;
            for(let j=0;j<frames;j++){
              let t=Math.max(0,Math.min(dur,(j/fps-.24)*speed));
              if(last!==t){hold=await shot(f,t,false,false,title+'   /   '+label);last=t}
              if(!proc.stdin.write(hold))await once(proc.stdin,'drain');
            }
            count+=frames;console.log(f,label,count)
          }
        }
      }finally{proc.stdin.end()}
      assert.equal((await done)[0],0);
    }
    assert.deepEqual(errs,[])
  }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
