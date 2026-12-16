import {JOB_ORDER} from '../packs/living_villages_bp/scripts/jobs.js';
import {paintInsignia} from './profession-insignia.mjs';
import {deflateSync} from 'node:zlib';
const crc=bytes=>{let c=0xffffffff;for(const b of bytes){c^=b;for(let n=0;n<8;n++)c=c&1?0xedb88320^(c>>>1):c>>>1;}return (c^0xffffffff)>>>0;};
const chunk=(type,data)=>{const name=Buffer.from(type),size=Buffer.alloc(4),sum=Buffer.alloc(4);size.writeUInt32BE(data.length);sum.writeUInt32BE(crc(Buffer.concat([name,data])));return Buffer.concat([size,name,data,sum]);};
export function outfit(index,pillager=false,role=["citizen",...JOB_ORDER][index],withInsignia=true){
 const w=64,h=64,rgba=Buffer.alloc(w*h*4),hue=(index*137.508)%360,s=.45,v=pillager?.35:.68;
 const f=n=>{const k=(n+hue/60)%6;return Math.round(255*v*(1-s*Math.max(0,Math.min(k,4-k,1))));},color=[f(5),f(3),f(1),255],dark=color.map((n,i)=>i===3?n:Math.round(n*.65)),gold=pillager?[172,177,174,255]:[225,189,92,255];
 const box=(x,y,dx,dy,c)=>{for(let a=x;a<x+dx;a++)for(let b=y;b<y+dy;b++){const o=(b*w+a)*4;for(let n=0;n<4;n++)rgba[o+n]=c[n];}};
 box(16,20,24,24,color);box(44,20,16,24,color);box(0,40,16,18,dark);box(16,33,24,3,dark);box(0,0,32,3,color);
 // Retain the original front detailing and palette. The semantic back glyph
 // below is the readable role identifier; all artwork is code-authored.
 box(19,23,7,7,dark);for(let bit=0;bit<6;bit++)if(index+1&(1<<bit))box(20+bit%3*2,24+Math.floor(bit/3)*2,1,1,gold);
 box(29,21,2,12,gold);box(46,25,3,4,gold);
 if(withInsignia)paintInsignia(box,role,pillager);
 return png(rgba,w,h);
}
export function png(rgba,w=64,h=64){
 const rows=Buffer.alloc(h*(w*4+1));for(let y=0;y<h;y++)rgba.copy(rows,y*(w*4+1)+1,y*w*4,(y+1)*w*4);
 const ihdr=Buffer.alloc(13);ihdr.writeUInt32BE(w);ihdr.writeUInt32BE(h,4);ihdr[8]=8;ihdr[9]=6;
 return Buffer.concat([Buffer.from([137,80,78,71,13,10,26,10]),chunk('IHDR',ihdr),chunk('IDAT',deflateSync(rows)),chunk('IEND',Buffer.alloc(0))]);
}
