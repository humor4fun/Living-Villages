// Particle-only views of a caller's frozen construction plan. Never writes world/save state.
export const SURVEY_HELP='Particles mark the full building envelope and the two-block walk-out approaches. Buried levels are included below the entrance; moats and bridges are inside the building footprint. Clear obstructing blocks and paths manually. Keep player buildings, containers and equipment intact; choose another design or suitable clearing if they conflict. Clearing order / status offers review, staff approval and cancellation; destructive clearing is pending native verification. The frame is shared, lasts two minutes, and is not a reservation: construction checks the terrain again.';
export function surveyFrame(plan,origin){
 const {width,depth,height}=plan;
 if(![width,depth,height].every(n=>Number.isInteger(n)&&n>0&&n<=512)||![origin.x,origin.y,origin.z].every(Number.isInteger))throw Error('Invalid frozen survey bounds');
 const min={...origin},max={x:origin.x+width,y:origin.y+height,z:origin.z+depth};
 const exits=(plan.exits?.length?plan.exits:[{...plan.entry,side:'front'}]).filter(e=>Number.isInteger(e.x)&&Number.isInteger(e.y)&&Number.isInteger(e.z));
 const approaches=exits.flatMap(e=>{const dx=e.side==='west'?-1:e.side==='east'?1:0,dz=e.side==='rear'?1:e.side==='front'?-1:0;return [1,2].map(n=>({x:origin.x+e.x+dx*n,y:origin.y+e.y,z:origin.z+e.z+dz*n}));});
 const lines=[];
 for(const y of [min.y,max.y]){lines.push([{x:min.x,y,z:min.z},{x:max.x,y,z:min.z}],[{x:max.x,y,z:min.z},{x:max.x,y,z:max.z}],[{x:max.x,y,z:max.z},{x:min.x,y,z:max.z}],[{x:min.x,y,z:max.z},{x:min.x,y,z:min.z}]);}
 for(const x of [min.x,max.x])for(const z of [min.z,max.z])lines.push([{x,y:min.y,z},{x,y:max.y,z}]);
 for(const p of approaches)lines.push([p,{...p,y:p.y+2}]);
 // Bounded sampling retains every edge, even on a huge landmark; no per-cell particles.
 const points=lines.flatMap(([a,b])=>{const length=Math.hypot(b.x-a.x,b.y-a.y,b.z-a.z),steps=Math.min(8,Math.max(1,Math.ceil(length/4)));return Array.from({length:steps+1},(_,i)=>({x:a.x+(b.x-a.x)*i/steps,y:a.y+(b.y-a.y)*i/steps,z:a.z+(b.z-a.z)*i/steps}));});
 return {min,max,width,depth,height,approaches,points};
}
export function surveyText(plan,origin){
 const f=surveyFrame(plan,origin),entryY=origin.y+(plan.entry?.y??1);
 return `Survey: ${f.width} wide × ${f.depth} deep × ${f.height} high. Origin ${origin.x}, ${origin.y}, ${origin.z}; envelope ends at ${f.max.x}, ${f.max.y}, ${f.max.z} (exclusive). Entrance Y ${entryY}; ${Math.max(0,entryY-origin.y-1)} blocks below entrance ground. ${f.approaches.length/2} two-block walk-out approach(s), two blocks of headroom.`;
}
export function createSurveyPreviews({tick,current,loaded,viewers,emit}){
 const active=new Map();let offset=0;
 return {has:id=>active.has(id),hide:id=>active.delete(id),show(id,binding,plan,origin){const frame=surveyFrame(plan,origin);active.set(id,{binding,frame,until:tick()+2400});return frame;},step(){
  let budget=256;const rows=[...active];const start=rows.length?offset++%rows.length:0;
  for(let i=0;i<rows.length;i++){const [id,s]=rows[(start+i)%rows.length];if(tick()>=s.until||current(id)!==s.binding||!viewers(id)||![s.frame.min,...s.frame.points].every(loaded)){active.delete(id);continue;}
   for(const point of s.frame.points)try{if(budget--<=0)break;emit(point);}catch{/* Unloaded/client particle limits must never affect construction. */}
  }
 }};
}
