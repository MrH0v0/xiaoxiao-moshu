// Bake the approved pixel renderer into transparent layers for Minecraft's GuiGraphics.
// PLAYWRIGHT_PATH may point to an existing installation. No game client is used here.
const { chromium } = require(process.env.PLAYWRIGHT_PATH || 'playwright');
const fs = require('node:fs/promises');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const root = path.resolve(__dirname, '../../..');
const out = path.join(root, 'src/main/resources/assets/cleavetime/textures/gui/mind');

async function main() {
  await fs.mkdir(out, {recursive:true});
  const browser=await chromium.launch({channel:'chrome',headless:true});
  try {
    const page=await browser.newPage();
    await page.goto(pathToFileURL(path.join(__dirname,'index.html')).href+'?capture');
    await page.evaluate(()=>window.menuPreview.ready);
    const files=await page.evaluate((requested)=>{
      const files={};
      function atlas(name,w,h,count,cols,draw) {
        if(requested.length && !requested.includes(name))return;
        const sheet=newLayer(cols*w,Math.ceil(count/cols)*h),target=context(sheet),tile=newLayer(w,h),c=context(tile);
        for(let i=0;i<count;i++){
          c.clearRect(0,0,w,h);c.save();draw(c,i);c.restore();
          target.drawImage(tile,(i%cols)*w,Math.floor(i/cols)*h);
        }
        files[name]=sheet.toDataURL('image/png').split(',')[1];
      }
      atlas('item_ea',64,64,1,1,c=>ruptureSword(c,0,false));
      atlas('ocean',312,212,32,4,(c,i)=>{
        const t=i/8;c.translate(-96,0);ambientSea(c,t);
        c.drawImage(currents[i],sea.x,sea.y+Math.round(Math.sin(t*TAU/4)*1.15));
      });
      for(const [id,p] of Object.entries(fragments)){
        atlas('bubble_'+id,64,64,64,8,(c,i)=>{
          const idle=i<16,age=idle?0:i<40?(i-16)/16:2+(i-40)/12;
          const t=idle?i/4:age;
          c.translate(32-p.x,32-p.y);drawWorldlet(c,id,t,idle?null:id,12,false,age);
        });
        const x=Math.min(p.x,CX)-15,y=Math.min(p.y,CY)-15,w=Math.max(p.x,CX)-x+15,h=Math.max(p.y,CY)-y+15;
        atlas('stream_'+id,w,h,16,4,(c,i)=>{c.translate(-x,-y);current(c,id,i*.98/16);});
      }
      atlas('clock_bed',216,216,1,1,c=>c.drawImage(bed,108-CX,108-CY));
      const shell=drawClock.toString()
        .replace('c.drawImage(bed,0,0);','')
        .replace(/for\(const w of wheels\)c\.drawImage\(rotated\(w,t\).*?;\s*/,'')
        .replace('clockHand(c,loaded*STEP,false);clockHand(c,aim,true);','');
      if(shell.includes('rotated(w,t)')||shell.includes('clockHand(c,aim'))throw Error('Clock layers changed');
      const shellAt=eval('('+shell+')');
      atlas('clock_face',216,216,16,4,(c,i)=>{shellAt(i/(16*.82),0,12,0);c.drawImage(secondary,108-CX,108-CY);});
      for(const id of ['brass','copper','pinion'])atlas(id,pictures[id].width,pictures[id].height,1,1,c=>c.drawImage(pictures[id],0,0));
      atlas('hour_lit',48,48,12,4,(c,i)=>{
        const h=i+1,[x,y]=polar(CX,CY,70,h*STEP);c.translate(24-x,24-y);shadowWell(c,h,0);
        const num=digit(h,'#fff4ba');c.drawImage(num,x-Math.floor(num.width/2),y-6);
      });
      atlas('hands',20,84,2,2,(c,i)=>{c.translate(10-CX,66-CY);clockHand(c,0,i===1);});
      atlas('pivot',16,16,1,1,c=>{shellAt(0,0,12,0);c.drawImage(secondary,CX-8,CY-8,16,16,0,0,16,16);});
      return files;
    },process.argv.slice(2));
    for(const [name,body] of Object.entries(files)){
      const file=name==='item_ea'?path.resolve(out,'../../item/ea.png'):path.join(out,name+'.png');
      await fs.writeFile(file,Buffer.from(body,'base64'));
    }
    console.log('Exported '+Object.keys(files).length+' transparent Minecraft GUI layers');
  } finally { await browser.close(); }
}
main().catch(err=>{console.error(err);process.exitCode=1;});
