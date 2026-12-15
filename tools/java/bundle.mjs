import fs from 'node:fs';
import path from 'node:path';

// A deliberately small linker for this trusted, named-import-only source graph.
// Reject unsupported module syntax rather than silently changing its meaning.
export function bundle(entry, exports, sources=new Map()) {
 const modules=new Map(),required=new Map([[path.resolve(entry),new Set(exports)]]),order=[],visiting=new Set();
 function visit(file){
  file=path.resolve(file);if(modules.has(file))return;
  if(visiting.has(file))throw new Error('Circular generator module: '+file);
  visiting.add(file);let source=sources.get(file)??fs.readFileSync(file,'utf8');const imports=[];
  source=source.replace(/import\s*\{([^}]+)\}\s*from\s*["']([^"']+)["'];?/g,(_,names,spec)=>{
   if(!spec.startsWith('.'))throw new Error('External generator import: '+spec);
   const dependency=path.resolve(path.dirname(file),spec),bindings=names.split(',').map(n=>n.trim());
   if(bindings.some(n=>!/^[A-Za-z_$][\w$]*$/.test(n)))throw new Error('Unsupported generator binding');
   if(!required.has(dependency))required.set(dependency,new Set());
   bindings.forEach(n=>required.get(dependency).add(n));imports.push({dependency,bindings});return '';
  });
  // Plain re-exports only; every requested binding is validated by the JS engine.
  source=source.replace(/export\s*\{[^}]+\};?/g,'').replace(/\bexport\s+(?=(?:const|let|function|class)\b)/g,'');
  if(/\bimport\s*(?:\(|["'{*])|\bexport\s/.test(source))throw new Error('Unsupported module syntax: '+file);
  for(const i of imports)visit(i.dependency);
  visiting.delete(file);modules.set(file,{source,imports});order.push(file);
 }
 visit(entry);
 const ids=new Map(order.map((file,i)=>[file,'m'+i]));
 return '(()=>{\n"use strict";\n'+order.map(file=>{
  const {source,imports}=modules.get(file);return 'const '+ids.get(file)+'=(()=>{\n'+imports.map(i=>'const {'+i.bindings.join(',')+'}='+ids.get(i.dependency)+';').join('\n')+'\n'+source+'\nreturn {'+[...required.get(file)].join(',')+'};\n})();';
 }).join('\n')+'\nreturn '+ids.get(path.resolve(entry))+';\n})()';
}
