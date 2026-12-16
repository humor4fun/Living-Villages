// Node 22's native test event stream; stdout/stderr remain separate raw logs.
// A terminal marker distinguishes a complete reporter stream from truncation.
export default async function* (events) {
  let count = 0;
  for await (const event of events) {
    yield JSON.stringify(event) + '\n';
    count++;
  }
  yield JSON.stringify({type: 'lv:report:end', events: count}) + '\n';
}
