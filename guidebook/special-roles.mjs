// These are existing runtime identities. Proposed role services belong in their own features.
export function specialRolePages(F,U){
 const {person,callout,table}=U;
 const roles=F.specialRoles;
 const belongs={builder:'The friendly settlement creates and manages its builder.',foreman:'Belongs to a hostile settlement; cannot be assigned by a friendly Mayor.',citizen:'The Mayor can return a managed worker to this no-profession state.',caravan_crew:'Convoys manage their own membership, routes and cargo.'};
 return [{id:'special-roles',topic:'people',title:'Four roles beyond the profession list',subtitle:'Forty-one professions. Four other identities that make a settlement work.',body:`
 <div class="people-line">${roles.map(role=>person(role.art,role.name).replace('<figure ',`<figure id="role-${role.id}" data-special-role="${role.id}" `)).join('')}</div>
 ${table(['Role','How it belongs'],roles.map(role=>[role.name,belongs[role.id]]))}
 ${callout('Read the catalog; keep each identity','In Bedrock, speak to a friendly Mayor and choose Read role catalog. In Java, use /livingvillages rolecatalog [page] (pages 1-5). The Mayor can assign the 41 professions or Ordinary Resident. Builders, foremen and crew are not assignable professions.')}
 ${table(['Role','Bedrock','Java preview'],roles.map(role=>[role.name,role.id==='builder'?'Commissioned construction':role.id==='foreman'?'Autonomous hostile construction':role.id==='citizen'?'Housing; can take a profession':'Travels with physical convoys',role.java.available?(role.id==='builder'?'Commissioned construction':'Housing; can take a profession'):'Not available']))}
`}];
}
