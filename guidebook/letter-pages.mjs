// Authored page breaks. Each number marks the last complete block on a sheet.
// Keep prose, figures and individual instructions intact, even when they
// contain nested lists. The browser gate measures the resulting sheets.
const breaks = {
  builder: [3],
  'supply-graph': [3],
  'worker-stores': [2, 4, 6, 7, 8],
  'quarry-upgrades': [2,4],
  'straight-pipes': [3],
  'pump-tiers': [2],
  'mining-crews': [2],
  'bath-recovery': [2],
  'survey-plots': [1],
  'building-character': [1],
  'building-plaque': [3],
  'special-roles': [4],
  'pillager-life': [2],
  'hostile-sites': [1],
  'bedrock-install': [2],
  'commands-java-public-furnishings': [1],
};

function blocks(body) {
  // The templates emit balanced tags and escape player-facing text. Slice
  // the original markup so links, attributes and inline whitespace survive.
  const parts = [], stack = [];
  let start = 0;
  for (const match of body.matchAll(/<(\/?)([a-z][\w-]*)\b[^>]*>/gi)) {
    const [, closing, name] = match;
    if (closing) {
      if (stack.pop() !== name) throw Error('Unbalanced guide element: ' + name);
    } else if (!['img','br','hr','wbr','source','col','input'].includes(name) && !match[0].endsWith('/>')) {
      stack.push(name);
    }
    if (!stack.length) {
      const end = match.index + match[0].length;
      parts.push(body.slice(start,end).trim());
      start = end;
    }
  }
  if (stack.length || body.slice(start).trim()) throw Error('Expected complete guide blocks');
  return parts;
}

function divide(items, cuts) {
  const edges = [0,...cuts,items.length];
  return edges.slice(1).map((end,i) => {
    if (end <= edges[i] || end > items.length) throw Error('Invalid field guide page break');
    return items.slice(edges[i],end).join('');
  });
}

function group(markup,cuts) {
  const start = markup.slice(0,markup.indexOf('>')+1);
  const end = markup.slice(markup.lastIndexOf('</'));
  if (/\sid=/.test(start)) throw Error('Cannot repeat a guide anchor');
  return divide(blocks(markup.slice(start.length,-end.length)),cuts).map(part => start + part + end);
}

function spread(id, body) {
  if (breaks[id]) return divide(blocks(body),breaks[id]);
  const rows = blocks(body);
  const [first,second,third,...rest] = rows;
  switch (id) {
    case 'field-and-forest': {
      const [orders,supplies] = group(second,[2]);
      const [plot,tools,stock] = group(rows[8].replace(' id="gardener-public-plots"',''),[3,5]);
      return [first,orders,supplies+third+rows[3]+rows[4],rows.slice(5,8).join(''),
        plot.replace('<div>','<div id="gardener-public-plots">'),tools,stock+rows[9]];
    }
    case 'useful-objects': {
      const [heading,grid] = blocks(first.slice(first.indexOf('>')+1,-10));
      const [tools,markers] = group(grid,[4]);
      return [first.slice(0,first.indexOf('>')+1)+heading+tools+'</section>',markers+second+third];
    }
    case 'moats-and-gardens': {
      const [cost,care] = group(second,[4]);
      return [first,cost,care+third];
    }
    case 'java-preview': {
      const [head,table] = blocks(first.slice(7,-8));
      return [...group(table,[4,7]).map(rows => '<table>'+head+rows+'</table>'),second,rows.slice(2).join('')];
    }
    case 'explorers-and-crews': {
      const [outbound,back] = group(second,[2]);
      return [first+outbound,back,rows.slice(2).join('')];
    }
    case 'bread-food-orders':
    case 'miller-flour': return [first+second,third,rest.join('')];
    case 'herbalist-clinic-supplies': return [first,second,rows.slice(2).join('')];
    case 'tailor-commissions': return [first+second+third,...group(rest[0],[3]),rest.slice(1).join('')];
    case 'town-clerk-ledger': return [first,second,rows.slice(2).join('')];
    case 'commands-java-build': {
      const [a,b] = group(second,[5]);
      return [first+a,b+third];
    }
    case 'commands-java-workers': {
      const [a,b] = group(first,[5]);
      return [a,b+second];
    }
    case 'commands-java-settlement': return [...group(first,[5,8]),rows.slice(1).join('')];
    case 'commands-java-orders': {
      const [a,...others] = group(second,[4,8,12]);
      return [first+a,...others,rows.slice(2).join('')];
    }
    case 'commands-java-public-spaces': return [first,second,third];
    case 'commands-java-services': {
      const groups = group(first,[3,6,10,14,19,24]);
      groups[groups.length-1] += second;
      return groups;
    }
    default: return null;
  }
}

export function paginate(page) {
  const bodies = spread(page.id,page.body);
  if (!bodies) return [page];
  const text = html => html.replace(/<[^>]*>|\s+/g,'');
  if (text(bodies.join('')) !== text(page.body) && page.id !== 'java-preview') throw Error('Lost text in '+page.id);
  return bodies.map((body,index) => {
    const subtitle = 'Part '+(index+1)+' of '+bodies.length;
    return {...page,body, id:index ? page.id+'-part-'+(index+1) : page.id,
      bookmarkTitle:(page.bookmarkTitle || page.title)+' · '+subtitle,
      subtitle:index ? subtitle : page.subtitle};
  });
}
