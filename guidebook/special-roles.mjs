import {supplyProfile,economicGroup} from './supply.mjs';
// These are existing runtime identities. Proposed role services belong in their own features.
export function specialRolePages(F,U){
 const {person,callout,table}=U;
 const roles=F.specialRoles;
 const belongs={builder:'Visit the Village Builder to choose buildings and deliver materials.',foreman:'Watch hostile construction from a safe distance; a friendly Mayor cannot assign this role.',citizen:'Choose Ordinary Resident at the Mayor to return a worker to village life without a profession.',caravan_crew:'Travel with the convoy or trade with its merchants; the Mayor cannot assign its crew.'};
 return [{id:'special-roles',topic:'people',title:'Four roles beyond the profession list',subtitle:'Forty-one professions. Four other identities that make a settlement work.',body:`
 <div class="people-line">${roles.map(role=>person(role.art,role.name).replace('<figure ',`<figure id="role-${role.id}" data-special-role="${role.id}" data-economic-group="${economicGroup('role',role.id)}" `)).join('')}</div>
 <span id="profession-citizen"></span>
 ${table(['Role','What you can do'],roles.map(role=>[role.name,belongs[role.id]]))}
 <p>Look for the hammer on a Village Builder, the standard on a hostile Pillager Foreman, and the door on an Ordinary Resident. Caravan crew wear wagon signs; coin, shield, crop and anvil details distinguish their positions. Raider cloaks carry the same signs. Java’s registered hostile resident and foreman renderers keep native illager faces beneath silver outfit marks. Physical caravan crews remain unavailable in the Java preview.</p>
 <div class="insignia-directory">${U.insigniaExample?['builder','foreman','citizen','caravan_worker','caravan_trader','caravan_guard_crew','caravan_farmer','caravan_blacksmith'].map(U.insigniaExample).join(''):''}</div>
 ${roles.map(role=>supplyProfile('role',role.id,U)).join('')}
 ${callout('Read the catalog; keep each identity','In Bedrock, interact normally with a friendly Mayor and choose Read role catalog. In Java, use /livingvillages rolecatalog [page] (pages 1-5). The Mayor can assign the 41 professions or Ordinary Resident. Builders, foremen and crew are not assignable professions.')}
 ${table(['Role','Bedrock','Java preview'],roles.map(role=>[role.name,role.id==='builder'?'Commissioned construction':role.id==='foreman'?'Autonomous hostile construction':role.id==='citizen'?'Housing; can take a profession':'Travels with physical convoys',role.java.available?(role.id==='builder'?'Commissioned construction':'Housing; can take a profession'):'Not available']))}
`}];
}
