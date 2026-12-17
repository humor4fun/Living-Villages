// Authored source only. Whole-guide rendering remains a separate admitted task.
export function pumpTierGuide() {
 const rows=[
 [1,1,'Iron','1 piston + 2 redstone + 6 iron ingots'],
 [2,2,'Redstone','1 tier 1 pump + 4 iron ingots + 4 redstone'],
 [3,3,'Lapis','1 tier 2 pump + 8 iron blocks'],
 [4,5,'Gold','1 tier 3 pump + 4 gold ingots + 4 redstone'],
 [5,6,'Emerald','1 tier 4 pump + 8 gold blocks'],
 [6,8,'Diamond','1 tier 5 pump + 4 diamonds + 4 redstone'],
 [7,10,'Obsidian','1 tier 6 pump + 8 diamond blocks'],
 [8,15,'Netherite','4 tier 7 pumps (2 × 2)']];
 const colors=['#bababa','#b52b22','#294fa2','#ebbf42','#2ca269','#50d7dc','#362947','#625451'];
 return `<figure><svg viewBox="0 0 640 95" role="img" aria-label="Eight pump tier body materials with gold outlet arrows">${rows.map(([tier,speed],i)=>`<g transform="translate(${i*80},0)"><rect x="12" y="6" width="56" height="44" fill="${colors[i]}" stroke="#222"/><path d="M22 28H57L48 19M57 28L48 37" fill="none" stroke="#f5cf52" stroke-width="4"/><text x="40" y="67" text-anchor="middle">T${tier}</text><text x="40" y="87" text-anchor="middle">${speed} b/s</text></g>`).join('')}</svg><figcaption>Body material identifies the tier; the gold arrow always points toward the outlet. Controls show tier and blocks per second.</figcaption></figure>
 <table><thead><tr><th>Tier</th><th>Blocks/second</th><th>Body</th><th>Exact crafting input → one pump</th></tr></thead><tbody>${rows.map(row=>`<tr data-recipe="living_villages:item_pump${row[0]===1?'':'_tier'+row[0]}" data-result-count="1">${row.map(value=>`<td>${value}</td>`).join('')}</tr>`).join('')}</tbody></table>
 <p>Use a crafting table in either edition. Every upgrade consumes its prior pumps, including all four tier 7 pumps for tier 8. Odd tiers 3, 5 and 7 surround the prior pump with eight blocks; even tiers 2, 4 and 6 put the prior pump in the centre, four materials at the corners and redstone on the four edges. Tier 1 has piston in the centre, redstone above and below, and iron in both outer columns.</p>
 <p>Speed belongs to each individual item, captured when it leaves the source. A faster tier never extracts a bigger stack. Travel updates every loaded game tick (20 ticks per second), with fractional block positions. Full stores and broken or unloaded routes wait without catching up later. Real-time speed falls when the server runs below 20 ticks per second. Receipt checks and one-packet custody can delay the next extraction; blocks per second measures travel, not throughput.</p>
 <p>Old pumps and old pending packets become tier 1. To install another tier, finish delivery or return first, pause, craft the upgrade and replace the pump at the same position; restore its arrow and start it. If replaced while cargo is pending, restore the saved arrow and resume/review at the original position: retained cargo keeps its original tier, metadata and pinned route; the new tier applies to the next extraction. Java keeps its existing one-second durable receipt flush. No speed upgrade bypasses that check.</p>
 <p>A small gold tracer beside the pipe follows the item’s actual position and stops during route waits. The committed extraction and admission strokes last ceil(10 ÷ speed) ticks (at least one tick). Faster tiers shorten the collar stroke; waiting never simulates successful delivery. Reload does not replay a pulse.</p>`;
}
