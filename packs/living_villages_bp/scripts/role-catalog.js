import {JOBS,JOB_ORDER,CUSTOM_RESIDENT} from "./jobs.js";
import {PILLAGER_RESIDENT,PILLAGER_BUILDER} from "./factions.js";

// Informational identities, not a replacement for saved role IDs or entity lifecycles.
// Resident variant zero is citizen; JOB_ORDER owns the existing variants 1–41.
export const ROLE_CATALOG_VERSION=1;
const nativeResident="living_villages:resident";
const edition=(entityTypes,runtimeRole,available,description)=>({entityTypes,runtimeRole,available,description});
const professions=JOB_ORDER.map((id,index)=>({
 id,name:JOBS[id].name,kind:"profession",mayorAssignable:true,residentVariant:index+1,
 assignment:"Assign to a managed resident through the Mayor. Existing native villagers keep their own profession.",
 bedrock:edition([CUSTOM_RESIDENT,PILLAGER_RESIDENT],id,true,id==="clerk"?"A living housed Town Clerk at an accessible town hall lectern transcribes source-captured service receipts and supplies physical copies. The ledger keeps 64 detailed receipts plus a bounded, explicit older-outcome archive; source writes and archival capture facts even while the Clerk is absent. Mayor ledger controls (Java: /livingvillages ledger) show current shortages; copies cost paper, book and ink in a supplied reusable bundle. Stores stay freely accessible and recordkeeping never gates construction.":id==="storekeeper"?"Housed Storekeeper at an intact assigned station sorts whole native stacks between explicitly linked personal/public stores. Set categories and public stock targets in Mayor controls. No consumable sorting tool; native pack and accessible stores within eight blocks required. Live shortages/surplus are physical counts, separate from shop credit.":"Resident profession; work, trades and required supplies depend on the job."),
 java:edition([nativeResident],id,true,id==="clerk"?"A living housed Town Clerk at an accessible town hall lectern transcribes source-captured service receipts and supplies physical copies. The ledger keeps 64 detailed receipts plus a bounded, explicit older-outcome archive; source writes and archival capture facts even while the Clerk is absent. Mayor ledger controls (Java: /livingvillages ledger) show current shortages; copies cost paper, book and ink in a supplied reusable bundle. Stores stay freely accessible and recordkeeping never gates construction.":id==="storekeeper"?"Housed Storekeeper at an intact assigned station sorts linked native stacks. /livingvillages stock, storecategory and storetarget configure live orders. Merges prove each original native input before combined admission, including across chunk boundaries. An edited destination base pauses work; cancel returns the actually extracted inputs. No consumable tool; native pack and accessible stores within eight blocks required.":"Resident profession; consult the worker guide for current Java duties and services.")
}));
export const SPECIAL_ROLES=[
 {id:"builder",name:"Village Builder",kind:"special",mayorAssignable:false,residentVariant:null,art:"builder",
  assignment:"A friendly settlement creates and manages its own builder. This is not a Mayor profession assignment.",
  bedrock:edition(["living_villages:builder"],null,true,"Walks to funded commissions and places buildings in stages. Open the builder controls to choose and supply projects."),
  java:edition([nativeResident],"builder",true,"A settlement-owned resident marked as its builder walks to funded commissions and builds in stages.")},
 {id:"foreman",name:"Pillager Foreman",kind:"special",mayorAssignable:false,residentVariant:null,art:"foreman",
  assignment:"A hostile settlement manages its own foreman. A friendly Mayor cannot assign this role or change a resident's faction.",
  bedrock:edition([PILLAGER_BUILDER],null,true,"Builds the hostile settlement's autonomous commissions. Player controls for that settlement are read-only."),
  java:edition([],null,false,"Hostile settlement foremen are not implemented in the Java preview.")},
 {id:"citizen",name:"Ordinary Resident",kind:"special",mayorAssignable:true,residentVariant:0,art:"citizen",
  assignment:"Choose the ordinary resident/no-profession state through the Mayor; the same managed resident keeps its identity and carried items.",
  bedrock:edition([CUSTOM_RESIDENT,PILLAGER_RESIDENT],"citizen",true,"Fills an available home and can later take a profession. Casual hauling and cleanup are not implemented duties."),
  java:edition([nativeResident],"citizen",true,"The no-profession resident state can be chosen without replacing the entity. Casual hauling and cleanup are not implemented duties.")},
 {id:"caravan_crew",name:"Caravan Crew",kind:"special",mayorAssignable:false,residentVariant:null,art:"worker",
  assignment:"Convoys manage crew membership, route and cargo separately from settlement resident professions. A friendly Mayor cannot convert a resident into convoy crew.",
  bedrock:edition(["living_villages:caravan_crew"],null,true,"Travels with physical convoys in worker, trader, guard, farmer and blacksmith positions. Pack llamas remain separate animals."),
  java:edition([],null,false,"Physical caravan crews and their convoy lifecycle are not implemented in the Java preview.")}
];
export const ROLE_CATALOG={version:ROLE_CATALOG_VERSION,roles:[...professions,...SPECIAL_ROLES]};
export const roleInfo=id=>ROLE_CATALOG.roles.find(role=>role.id===id);
export const mayorRoleIds=()=>["citizen",...JOB_ORDER];
export const mayorAssignable=id=>roleInfo(id)?.mayorAssignable===true;
