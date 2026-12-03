import { createRequire } from 'node:module';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import './build-art.mjs';

// PNG export only. The shipped atlas, SVGs and Minecraft texture have no browser dependency.
const { chromium } = createRequire(import.meta.url)('playwright');
const local = file => new URL(file, import.meta.url);
const browser = await chromium.launch({channel:process.env.RUNE_CHROME_CHANNEL || 'chrome',headless:true});
try {
  const page=await browser.newPage({deviceScaleFactor:1});
  for(const id of ['poster','die']) {
    await page.goto(local(id+'.svg').href,{waitUntil:'load'});
    const size=await page.evaluate(()=>{
      const box=document.documentElement.viewBox.baseVal;
      return {width:box.width,height:box.height};
    });
    await page.setViewportSize(size);
    await page.evaluate(()=>document.fonts.ready);
    await page.screenshot({path:fileURLToPath(local(id+'.png')),animations:'disabled'});
  }
  const svg=readFileSync(local('sprites.svg'),'utf8');
  const pixels=await page.evaluate(async source=>{
    const image=new Image();
    const url=URL.createObjectURL(new Blob([source],{type:'image/svg+xml'}));
    try {
      image.src=url;
      await image.decode();
      const canvas=document.createElementNS('http://www.w3.org/1999/xhtml','canvas');
      canvas.width=image.naturalWidth;
      canvas.height=image.naturalHeight;
      const context=canvas.getContext('2d');
      context.drawImage(image,0,0);
      const rgba=context.getImageData(0,0,canvas.width,canvas.height);
      for(let offset=0; offset<rgba.data.length; offset+=4) {
        const ink=rgba.data[offset+3]>=96?255:0;
        rgba.data.fill(ink,offset,offset+4);
      }
      context.putImageData(rgba,0,0);
      return canvas.toDataURL('image/png').split(',')[1];
    } finally {
      URL.revokeObjectURL(url);
    }
  },svg);
  const textureDir=local('../../src/main/resources/assets/cleavetime/textures/rune/');
  mkdirSync(textureDir,{recursive:true});
  writeFileSync(new URL('foundation.png',textureDir),Buffer.from(pixels,'base64'));
} finally {
  await browser.close();
}
