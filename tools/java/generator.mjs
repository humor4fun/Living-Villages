import path from 'node:path';
import {bundle} from './bundle.mjs';
import {DESIGN_INDEX} from '../../packs/living_villages_bp/scripts/design-index.js';

export function generatorSource() {
 // Runtime requests create current plans with their saved faction style. Historic Java
 // jobs read their own full snapshot (or the historic exported seed-zero file).
 const current=Object.fromEntries(Object.entries(DESIGN_INDEX).filter(([key])=>key.endsWith(':crafted')));
 return bundle('tools/java/template.mjs',['nativeTemplate'],new Map([
  [path.resolve('packs/living_villages_bp/scripts/design-index.js'),'export const DESIGN_INDEX='+JSON.stringify(current)+';']
 ]));
}
