import {canvas,spiralStair} from "./architecture.js";
import {MEGAS,MEGA_VARIANTS,HISTORICAL_MEGA_VARIANTS} from "./mega-catalog.js";
// Every family has its own silhouette. Three compositions change real geometry,
// including courts, setbacks, rooflines, arcades and approach pavilions.
export function megaBlueprint(id,variant) {
  const historical=HISTORICAL_MEGA_VARIANTS[id];
  if(variant==="legacy")variant=(historical??MEGA_VARIANTS[id])?.[0];
  const oldRoof=historical?.includes(variant);
  const m=MEGAS[id],v=(oldRoof?historical:MEGA_VARIANTS[id])?.indexOf(variant);if(!m || v<0)throw new Error("Unknown mega structure");
  const {w,d,h,form}=m,c=canvas(id,variant,w,d,h,{floors:2,basementFloors:0,terrainMode:"flat",mega:true,inspiration:m.inspiration}),{p,set,box}=c;
  const cx=Math.floor(w/2),cz=Math.floor(d/2),S="stone_bricks",R="spruce_planks";
  box(0,0,0,w-1,0,d-1,"cobblestone");
  const shell=(x0,y,z0,x1,top,z1,t=S)=>{for(const x of [x0,x1])box(x,y,z0,x,top,z1,t);for(const z of [z0,z1])box(x0,y,z,x1,top,z,t);};
  const slab=(y,inset=1,t=S)=>box(inset,y,inset,w-1-inset,y,d-1-inset,t);
  const disc=(x,y,z,rx,rz,t=S,ring=false)=>{for(let a=Math.ceil(x-rx);a<=x+rx;a++)for(let b=Math.ceil(z-rz);b<=z+rz;b++){const q=((a-x)/rx)**2+((b-z)/rz)**2;if(q<=1 && (!ring || q>Math.max(0,1-3/Math.min(rx,rz))))set(a,y,b,t);}};
  const dome=(x,y,z,r,ry,t=R,oculus=0)=>{for(let dy=0;dy<=ry;dy++){const rad=r*Math.sqrt(Math.max(0,1-(dy/ry)**2));if(rad<oculus)continue;disc(x,y+dy,z,Math.max(.5,rad),Math.max(.5,rad),t,true);}};
  const cone=(x,y,z,r,top,t=R)=>{for(let dy=0;dy<=top;dy++){const rr=Math.floor(r*(1-dy/(top+1)));box(x-rr,y+dy,z-rr,x+rr,y+dy,z+rr,t);}};
  const tower=(x,z,r,top,roof=5)=>{shell(x-r,1,z-r,x+r,top,z+r);box(x-r,top,z-r,x+r,top,z+r,S);cone(x,top+1,z,r,roof);};
  const columns=(x0,z0,x1,z1,y,top,step=5)=>{for(let x=x0;x<=x1;x+=step)for(const z of [z0,z1])box(x,y,z,x+1,top,z+1,S);for(let z=z0;z<=z1;z+=step)for(const x of [x0,x1])box(x,y,z,x+1,top,z+1,S);};
  const windows=(x0,z0,x1,z1,y,top)=>{for(let yy=y;yy<=top;yy+=5){for(let x=x0+3;x<x1-1;x+=4)for(const z of [z0,z1])box(x,yy,z,x+1,yy+1,z,"glass");for(let z=z0+3;z<z1-1;z+=4)for(const x of [x0,x1])box(x,yy,z,x,yy+1,z+1,"glass");}};
  let deck=Math.min(h-12,24);
  if(form==="lattice") {
    deck=54+v*2;
    for(let y=1;y<h-4;y++) {
      const r=Math.max(1,Math.round((cx-2)*(1-y/(h-5))**1.65));
      for(const x of [cx-r,cx+r])for(const z of [cz-r,cz+r])set(x,y,z,S);
      const span=Math.max(1,2*r),a=Math.round((y%12)/11*span);
      for(const z of [cz-r,cz+r]){set(cx-r+a,y,z,S);set(cx+r-a,y,z,S);}
      for(const x of [cx-r,cx+r]){set(x,y,cz-r+a,S);set(x,y,cz+r-a,S);}
      if(y%22===0)box(cx-r-1,y,cz-r-1,cx+r+1,y,cz+r+1,R);
    }
    for(const y of [24+v*2,deck])box(cx-6,y,cz-6,cx+6,y,cz+6,S);
    box(cx,h-10,cz,cx,h-2,cz,S);
  } else if(form==="sphinx") {
    deck=15;
    // Rounded haunches, long body, paws, and an unmistakable human head.
    for(let y=1;y<=17;y++){const r=Math.max(5,10-Math.floor(Math.abs(y-8)/2));box(cx-r,y,19,cx+r,y,d-6,S);}
    for(const x of [cx-10,cx+6])box(x,1,7,x+4,5,27,S);
    box(cx-7,10,15,cx+7,26,26,S);box(cx-9,17,17,cx+9,25,25,R);
    box(cx-5,13,12,cx+5,23,15,S);box(cx-1,17,10,cx+1,21,12,S);
    for(const x of [cx-4,cx+3])box(x,21,11,x+1,22,12,"black_wool");box(cx-2,12,12,cx+2,13,12,"black_wool");
    box(cx+9,2,d-10,cx+13,3,d-7,S);
  } else if(["empire","burj","chrysler","flatiron"].includes(form)) {
    const body=h-(form==="flatiron" ? 10 : 22);deck=body-1;p.floors=Math.floor(body/5)+1;
    for(let y=1;y<=body;y++) {
      const inset=2+Math.floor(y/(form==="empire" ? 19-v*2 : 24))*2;
      const left=Math.min(cx-5,inset),right=w-1-left,back=d-1-left;
      if(form==="flatiron") {
        for(let z=3;z<d-3;z++){const r=Math.max(2,Math.floor((z-2)/(d-5)*(cx-3)));for(let x=cx-r;x<=cx+r;x++)if(x===cx-r || x===cx+r || z===d-4 || y%5===0)set(x,y,z,y%5 && (x+z)%4<2 ? "glass" : S);}
      } else {
        shell(left,y,left,right,y,back);if(y%5===0)box(left,y,left,right,y,back,"oak_planks");
        if(y%5===2 || y%5===3){for(let x=left+2;x<right-1;x+=4)for(const z of [left,back])set(x,y,z,"glass");for(let z=left+2;z<back-1;z+=4)for(const x of [left,right])set(x,y,z,"glass");}
        if(form==="burj")for(const [dx,dz] of [[-1,0],[1,0],[0,1]]){const r=Math.max(2,Math.floor(8*(1-y/body)));box(cx+dx*5-r,y,cz+dz*5-r,cx+dx*5+r,y,cz+dz*5+r,S);}
      }
    }
    if(form==="chrysler")for(let y=body+1;y<h-5;y++){const r=Math.max(1,8-Math.floor((y-body)/2));box(cx-r,y,cz-r,cx+r,y,cz+r,R);for(const x of [cx-r,cx+r])set(x,y,cz,"glass");}
    else cone(cx,body+1,cz,form==="flatiron" ? 3 : 5,h-body-4,S);
  } else if(form==="clock") {
    deck=h-27;shell(4,1,4,w-5,deck-8,d-5);windows(4,4,w-5,d-5,4,deck-13);
    for(let y=deck-10;y<=deck+2;y++)for(let a=-6;a<=6;a++)if(a*a+(y-(deck-4))**2<=36)for(const side of [0,1,2,3]) {
      const u=cx+a,t=y-(deck-4),type=(a===0 && t>=0 || t===0 && a<=0 || a*a+t*t>25) ? "black_wool" : "white_wool";
      if(side<2)set(u,y,side ? d-5 : 4,type);else set(side===2 ? 4 : w-5,y,cz+a,type);
    }
    shell(5,deck+4,5,w-6,deck+11,d-6);cone(cx,deck+12,cz,8,h-deck-15,R);
    for(const x of [4,w-5])for(const z of [4,d-5])cone(x,deck+5,z,2,12,S);
    set(cx,deck+5,cz,"bell");
  } else if(form==="stadium" || form==="colosseum") {
    deck=18+v;const rx=cx-2,rz=cz-2;
    for(let y=1;y<=deck;y++) {
      const innerX=form==="stadium" ? 21+Math.floor(y/3) : 10+Math.floor(y/3),innerZ=form==="stadium" ? 12+Math.floor(y/4) : 8+Math.floor(y/4);
      for(let x=1;x<w-1;x++)for(let z=1;z<d-1;z++) {
        const outer=((x-cx)/rx)**2+((z-cz)/rz)**2<=1;
        if(outer && (Math.abs(x-cx)>innerX || Math.abs(z-cz)>innerZ) && (y%3===1 || Math.abs(x-cx)>=rx-2 || Math.abs(z-cz)>=rz-2))set(x,y,z,S);
      }
      if(form==="colosseum" && y%8<6)for(let x=5;x<w-5;x+=6)for(const z of [3,d-4])box(x,y,z,x+2,y,z+1,"air");
    }
    if(form==="stadium") {
      box(cx-20,0,cz-11,cx+20,0,cz+11,"grass_block");
      for(const x of [cx-20,cx,cx+20])box(x,1,cz-11,x,1,cz+11,"white_carpet");for(const z of [cz-11,cz+11])box(cx-20,1,z,cx+20,1,z,"white_carpet");
      for(const x of [cx-20,cx+20]){for(const z of [cz-3,cz+3])box(x,1,z,x,4,z,"oak_fence");box(x,4,cz-3,x,4,cz+3,"white_wool");}
      for(const z of [3,d-4])box(4,deck+3,z,w-5,deck+3,z+1,R);
      if(v!==1)for(const x of [4,w-5])box(x,deck+3,5,x,deck+3,d-6,R);
    } else for(let y=deck+1;y<deck+6;y++)disc(cx,y,cz,rx,rz,S,true);
    // Observation gallery lives above the entrance tunnel, not on the pitch.
    deck=6; 
  } else if(["pyramid","chichen","angkor","borobudur","mont"].includes(form)) {
    const levels=form==="pyramid" ? 25 : form==="mont" ? 10 : 9,step=form==="pyramid" ? 1 : 2;
    deck=form==="pyramid" ? 20 : 22;
    for(let level=0;level<levels;level++) {
      const inset=2+level*step,yy=1+level*(form==="pyramid" ? 1 : 2);if(inset>=Math.min(cx,cz)-2)break;
      box(inset,yy,inset,w-1-inset,yy+(form==="pyramid" ? 0 : 1),d-1-inset,S);
    }
    if(form==="chichen")for(let n=0;n<20;n++){const z=3+n;box(cx-2,1,z,cx+2,n+1,z,S);box(cx-2,n+2,z,cx+2,n+3,z,"air");} 
    if(form==="angkor")for(const [x,z] of [[cx,cz],[cx-12,cz-12],[cx+12,cz-12],[cx-12,cz+12],[cx+12,cz+12]])cone(x,17,z,5,x===cx ? 17 : 11,S);
    if(form==="borobudur") {for(const r of [6,12,18])for(let a=0;a<8;a++){const x=cx+Math.round(Math.cos(a*Math.PI/4)*r),z=cz+Math.round(Math.sin(a*Math.PI/4)*r);cone(x,Math.max(4,22-r),z,2,5,S);}dome(cx,23,cz,5,9,S);}
    if(form==="mont"){shell(cx-7,20,cz-10,cx+7,31,cz+10);cone(cx,32,cz,6,11,R);for(const x of [cx-13,cx+13])tower(x,cz-4,3,19,5);}
  } else if(["parthenon","pantheon","taj","hagia","basil"].includes(form)) {
    deck=form==="parthenon" ? 15 : 20;
    if(form==="parthenon") {
      columns(3,9,w-5,d-5,1,15,5);box(2,16,8,w-3,17,d-3,S);
      for(let n=0;n<9;n++)box(2+n,18+n,8,w-3-n,18+n,d-3,R);
      shell(10,1,16,w-11,12,d-9);box(10,13,16,w-11,13,d-9,S);
    } else {
      const r=form==="basil" ? 7 : 13;
      for(let y=1;y<=17;y++)disc(cx,y,cz,r,r,S,true);dome(cx,18,cz,r,form==="pantheon" ? 18 : 14,R,form==="pantheon" ? 2 : 0);
      if(form==="pantheon"){columns(9,2,w-11,8,1,12,5);box(8,13,1,w-9,14,9,S);}
      if(form==="taj")for(const x of [5,w-6])for(const z of [5,d-6]){tower(x,z,2,24,5);dome(x,27,z,3,4,R);}
      if(form==="hagia"){for(const z of [cz-12,cz+12])dome(cx,12,z,9,10,R);for(const x of [4,w-5])for(const z of [4,d-5])tower(x,z,1,30,7);}
      if(form==="basil")for(let a=0;a<8;a++){const x=cx+Math.round(Math.cos(a*Math.PI/4)*13),z=cz+Math.round(Math.sin(a*Math.PI/4)*13),y=18+a%3*3;tower(x,z,3,y,0);for(let dy=0;dy<=10;dy++){const rr=Math.max(0,Math.round(5*Math.sin((dy+1)/12*Math.PI)));disc(x,y+1+dy,z,Math.max(.5,rr),Math.max(.5,rr),dy%3===v ? S : R,true);}} 
    }
  } else if(["notre","himeji","forbidden","versailles","neuschwanstein","alhambra"].includes(form)) {
    deck=20;
    if(form==="notre") {
      shell(8,1,5,w-9,15,d-5);for(let n=0;n<9;n++)box(7+n,16+n,4,w-8-n,16+n,d-4,R);
      for(const x of [6,w-7]){tower(x,10,5,30,4);for(let z=23;z<d-5;z+=7){box(x,1,z,x,10,z,S);for(let a=0;a<4;a++)set(x+(x<cx ? a : -a),11+a,z,S);}}
      for(let x=-4;x<=4;x++)for(let y=-4;y<=4;y++)if(x*x+y*y<=16)set(cx+x,12+y,5,"glass");
    } else if(form==="himeji") {
      for(let n=0;n<5;n++){const r=17-n*3,y=n*7+1;shell(cx-r,y,cz-r,cx+r,y+5,cz+r);box(cx-r-2,y+6,cz-r-2,cx+r+2,y+6,cz+r+2,R);windows(cx-r,cz-r,cx+r,cz+r,y+2,y+3);}deck=29;
    } else if(form==="forbidden") {
      for(let k=0;k<3;k++){const z=7+k*15;shell(8,1,z,w-9,7,z+9);box(6,8,z-2,w-7,8,z+11,R);box(9,9,z-1,w-10,10,z+10,R);}
      for(const x of [2,w-8])for(let z=7;z<d-10;z+=15)tower(x+2,z+4,2,7,4);
      deck=12;
    } else if(form==="versailles") {
      shell(3,1,12,w-4,16,d-5);windows(3,12,w-4,d-5,3,13);box(2,17,11,w-3,18,d-4,R);
      for(const x of [3,cx-8,w-20]){shell(x,1,4,x+16,20,13);box(x-1,21,3,x+17,22,14,R);}deck=18;
    } else if(form==="neuschwanstein") {
      shell(12,1,10,w-10,23,d-10);windows(12,10,w-10,d-10,4,19);
      if(oldRoof){
        // Exact published geometry, including its uncovered end strips.
        cone(cx+2,24,cz,10,12,R);
        tower(6,12,4,28,8);tower(w-7,d-11,3,32,6);tower(8,d-10,3,19,7);
      }else{
        // Cover the rectangular keep end-to-end, with one-block eaves.
        for(let n=0;n<12;n++)box(11+n,24+n,9,w-9-n,24+n,d-9,R);
        // Separate every spire from the eaves by at least one open column.
        tower(5,12,4,28,8);tower(w-5,d-11,2,32,6);tower(6,d-10,3,26,8);
      }
      deck=23;
    } else {
      shell(3,1,3,w-4,13,d-4);box(3,14,3,w-4,14,d-4,R);box(10,1,10,w-11,15,d-11,"air");
      columns(10,10,w-12,d-12,1,9,5);for(const x of [10,w-11])box(x,10,10,x,10,d-11,S);for(const z of [10,d-11])box(10,10,z,w-11,10,z,S);
      for(const x of [5,w-6])for(const z of [5,d-6])tower(x,z,3,20,3);deck=15;
    }
  } else if(form==="petra") {
    deck=22;box(2,1,13,w-3,h-8,d-3,S);box(7,1,16,w-8,16,d-5,"air");
    columns(7,8,w-9,8,1,18,7);columns(7,10,w-9,10,24,38,7);
    box(5,19,7,w-6,22,12,R);box(4,39,8,w-5,41,12,R);
    cone(cx,42,10,6,10,S);for(const x of [8,w-9])cone(x,40,10,4,7,R);
  } else if(form==="pisa") {
    deck=62;
    for(let y=1;y<=68;y++){const shift=Math.floor(y/17)-2,r=9;disc(cx+shift,y,cz,r,r,S,true);if(y%9===0)disc(cx+shift,y,cz,r+2,r+2,R);else if(y%9<7)for(let a=0;a<16;a++){const x=cx+shift+Math.round(Math.cos(a*Math.PI/8)*9),z=cz+Math.round(Math.sin(a*Math.PI/8)*9);set(x,y,z,S);}}
    dome(cx+2,69,cz,9,8,R);
  } else if(form==="needle" || form==="space") {
    deck=form==="needle" ? 65 : 48;
    for(let y=1;y<deck;y++){const r=form==="space" ? Math.max(3,Math.round(12*(1-y/deck))) : Math.max(3,6-Math.floor(y/18));for(const [dx,dz] of [[-1,-1],[1,-1],[0,1]])box(cx+dx*r,y,cz+dz*r,cx+dx*r+1,y,cz+dz*r+1,S);}
    for(let n=-4;n<=5;n++)disc(cx,deck+n,cz,12-Math.abs(n),12-Math.abs(n),n===0 || n===5 ? R : n>0 ? "glass" : S,true);
    box(cx,deck+6,cz,cx,h-3,cz,S);
  } else if(form==="brandenburg" || form==="arc") {
    deck=29;
    if(form==="brandenburg"){for(let x=5;x<w-5;x+=8)for(const z of [9,19])box(x,1,z,x+2,23,z+2,S);box(3,24,7,w-4,28,23,S);for(let n=0;n<5;n++)box(cx-8+n,29+n,11,cx+8-n,29+n,19,R);for(const x of [cx-6,cx-2,cx+2,cx+6])box(x,34,13,x+1,37,16,S);}
    else {box(4,1,7,w-5,39,d-8,S);for(let y=1;y<31;y++){const r=y<19 ? 9 : Math.floor(Math.sqrt(Math.max(0,81-(y-19)**2)));if(r)box(cx-r,y,6,cx+r,y,d-7,"air");}box(3,40,6,w-4,42,d-7,R);deck=39;for(const x of [6,w-8])for(let y=4;y<34;y+=6)box(x,y,6,x+1,y+2,6,R);}
  } else if(form==="bridge") {
    deck=19;box(2,8,cz-4,w-3,8,cz+4,"oak_planks");for(const z of [cz-5,cz+5])box(2,9,z,w-3,9,z,"oak_fence");
    for(const x of [16,w-17]){tower(x,cz,6,28,9);box(x-3,9,cz-7,x+3,15,cz+7,"air");}
    box(12,24,cz-2,w-13,24,cz+2,S);
    for(let x=2;x<w-2;x++){const y=Math.round(12+14*Math.abs(Math.sin(x/(w-1)*Math.PI*2)));for(const z of [cz-5,cz+5]){set(x,y,z,S);if(x%4===0)box(x,10,z,x,y,z,"oak_fence");}}
    // Dry viaduct: no terrain-spanning water assumptions or artificial river.
    for(let n=0;n<8;n++)box(2+n,n+1,cz-2,2+n,n+1,cz+2,S);
  } else if(form==="opera") {
    deck=10;box(2,1,2,w-3,4,d-3,S);
    for(let k=0;k<5;k++){const x=10+k*9,z=cz+(k%2 ? 6 : -5),hh=17+(k%3)*4;for(let dx=-7;dx<=7;dx++)for(let dz=-12;dz<=12;dz++){const yy=5+Math.round(hh*Math.max(0,1-Math.abs(dx)/8)*Math.max(0,1-Math.abs(dz)/13));if(yy<h-1)set(x+dx,yy,z+dz,R);}}
    shell(8,5,10,w-9,10,d-11,"glass");
  } else if(form==="spiral") {
    deck=31;for(let y=1;y<=34;y++){const r=10+Math.floor(y/4);disc(cx,y,cz,r,r,y%5===0 ? R : S,true);if(y%5===0)disc(cx,y,cz,r,r,"oak_planks");}dome(cx,35,cz,9,7,"glass");
    for(let n=0;n<150;n++){const a=n*Math.PI/12,r=11+Math.floor(n/24);if(r>18)break;const x=cx+Math.round(Math.cos(a)*r),z=cz+Math.round(Math.sin(a)*r);set(x,1+Math.floor(n/5),z,R);}
  } else if(form==="crystal") {
    deck=15;for(let x=3;x<w-3;x+=7)for(let z=3;z<d-3;z+=7)box(x,1,z,x,16,z,S);
    shell(3,1,3,w-4,15,d-4,"glass");box(3,16,3,w-4,16,d-4,"glass");
    for(let n=0;n<8;n++)box(2,17+n,cz-9+n,w-3,17+n,cz+9-n,"glass");
    for(const x of [9,w-10])for(let z=9;z<d-9;z+=9){box(x,1,z,x,3,z,"oak_log");box(x-2,4,z-2,x+2,4,z+2,"oak_leaves",{persistent_bit:true,update_bit:false});}
  }
  // Composition variants add real courts/pavilions and different balconies.
  if(v===1)for(const x of [1,w-3])for(let z=2;z<d-2;z+=4){set(x,1,z,"oak_leaves",{persistent_bit:true,update_bit:false});set(x,1,z+1,"poppy");}
  if(v===2){for(const x of [2,w-4])for(const z of [2,d-4]){box(x,1,z,x+1,5,z+1,S);box(x-1,6,z-1,x+2,6,z+2,R);}for(const z of [1,d-2])box(4,1,z,w-5,1,z,"oak_fence");}
  // Functional visitor rooms and a real spiral stair keep monuments explorable.
  // Arenas place their gallery above the entrance, leaving their playing area open.
  const sz=["stadium","colosseum"].includes(form) ? 7 : cz;
  const foyer=c.room(form==="sphinx" || form==="pyramid" || form==="petra" ? "treasury" : "exhibition_hall",cx-4,0,2,cx+4,8,S);
  c.door(cx,1,2);c.door(cx,1,8);foyer.point={x:cx,y:1,z:4};
  set(cx-3,1,3,"bookshelf");set(cx+3,1,3,"barrel");set(cx-3,3,7,"lantern",{hanging:true});
  const upper=c.room("observatory",cx-4,deck,sz-4,cx+4,sz+4,S);upper.point={x:cx-3,y:deck+1,z:sz-2};
  box(cx-2,1,sz-2,cx+2,deck+3,sz+2,"air");
  // Corridor reaches the first stair step from the entry and rear foyer door.
  box(cx-1,0,0,cx+1,0,Math.max(8,sz-2),S);box(cx-1,1,0,cx+1,3,Math.max(8,sz-2),"air");
  spiralStair(c,cx,sz,0,deck);
  set(cx+3,deck+1,sz-3,"lectern");set(cx+3,deck+3,sz+3,"lantern",{hanging:true});
  p.viewpoints.push({...upper.point});p.modules.push({kind:form,composition:v,inspiration:m.inspiration});
  return p;
}
