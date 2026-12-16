// Passive npm bridge. The Python coordinator alone owns worker groups/leases.
import {spawn} from 'node:child_process';
import {createHash} from 'node:crypto';
import {readFileSync, readdirSync, lstatSync, existsSync, realpathSync, writeFileSync,
  openSync, readSync, closeSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import path from 'node:path';

const root = fileURLToPath(new URL('../../', import.meta.url));
const required = ['output', 'budget-file', 'slot-grant', 'timeout', 'admission-timeout',
  'rss-limit-mib', 'workers', 'wrapper-reservation', 'runtime-binding'];
const positive = value => value.trim() !== '' && Number.isFinite(Number(value)) && Number(value) > 0;

function digest(file) {
  const hash = createHash('sha256'), fd = openSync(file, 'r'), buffer = Buffer.alloc(64 * 1024);
  try {
    let count;
    while ((count = readSync(fd, buffer)) > 0) hash.update(buffer.subarray(0, count));
    return hash.digest('hex');
  } finally { closeSync(fd); }
}

function pinPython(binding) {
  if (!lstatSync(binding).isFile()) throw Error('Regular frozen runtime binding required');
  const bytes = readFileSync(binding), freeze = JSON.parse(bytes);
  const runtime = freeze.binding?.runtime;
  if (freeze.schema_version !== 1 || !runtime || typeof runtime.python_path !== 'string' ||
      !path.isAbsolute(runtime.python_path) || !/^[a-f0-9]{64}$/.test(runtime.python_sha256))
    throw Error('Frozen absolute Python path and SHA-256 required');
  let python;
  try { python = realpathSync(runtime.python_path); }
  catch (err) { throw Error('Pinned Python unavailable: ' + err.message); }
  if (python !== runtime.python_path || !lstatSync(python).isFile())
    throw Error('Frozen Python path must be a canonical absolute executable');
  const pinned = {path: python, sha256: runtime.python_sha256, binding,
    binding_sha256: createHash('sha256').update(bytes).digest('hex')};
  checkPython(pinned);
  return pinned;
}

function checkPython(pinned) {
  if (digest(pinned.binding) !== pinned.binding_sha256) throw Error('Frozen runtime binding changed');
  if (digest(pinned.path) !== pinned.sha256) throw Error('Pinned Python SHA-256 mismatch or mutation');
}

export function options(args) {
  if (args[0] !== '--isolated') throw Error('Only --isolated is supported; use no arguments for serial');
  const values = {};
  for (let i = 1; i < args.length; i += 2) {
    const key = args[i].startsWith('--') ? args[i].slice(2) : '';
    const value = args[i + 1];
    if (!required.includes(key) || Object.hasOwn(values, key) || !value || value.startsWith('--'))
      throw Error('Unsupported, duplicate, positional or missing option: ' + args[i]);
    values[key] = value;
  }
  if (required.some(key => !Object.hasOwn(values, key))) throw Error('All admission/bounds options are required');
  for (const key of ['timeout', 'admission-timeout', 'rss-limit-mib'])
    if (!positive(values[key])) throw Error('Finite positive bound required: ' + key);
  if (values.workers !== '2') throw Error('Exactly two workers required');
  return values;
}

function preflight(v) {
  if (process.platform !== 'linux') throw Error('Isolated npm requires Linux /proc and Python 3; serial remains portable');
  if (!process.version.startsWith('v22.')) throw Error('Isolated npm requires Node 22');
  for (const key of ['NODE_OPTIONS', 'NODE_TEST_CONTEXT', 'NODE_V8_COVERAGE'])
    if (process.env[key]) throw Error('Ambient Node context refused: ' + key);
  const rows = JSON.parse(readFileSync(path.join(root, 'tests/inventory.json'), 'utf8'));
  const files = readdirSync(path.join(root, 'tests')).filter(p => p.endsWith('.test.js')).sort();
  if (!Array.isArray(rows) || !rows.length) throw Error('Empty canonical inventory');
  const names = rows.map(row => {
    if (Object.keys(row).sort().join(',') !== 'path,weight' ||
        !/^tests\/[a-z0-9-]+\.test\.js$/.test(row.path) ||
        !Number.isInteger(row.weight) || row.weight < 1 || row.weight > 4 ||
        !lstatSync(path.join(root, row.path)).isFile()) throw Error('Invalid canonical inventory');
    return row.path.slice(6);
  }).sort();
  if (JSON.stringify(names) !== JSON.stringify(files)) throw Error('Canonical full inventory required; subsets/duplicates refused');
  // Resolve caller paths once; the runner cwd and source root are always pinned.
  for (const key of ['output', 'budget-file', 'wrapper-reservation', 'runtime-binding']) v[key] = path.resolve(v[key]);
  try {
    lstatSync(v.output);
    throw Error('Fresh output directory required');
  } catch (err) {
    if (err.code !== 'ENOENT') throw err;
  }
  const reservation = v['wrapper-reservation'];
  if (!lstatSync(reservation).isFile()) throw Error('Regular separate wrapper reservation required');
  const bytes = readFileSync(reservation);
  const row = JSON.parse(bytes);
  if (row.schema !== 1 || row.grant !== v['slot-grant'] || row.npm_node_wrappers !== 2 ||
      !Number.isFinite(row.reserved_memory_mib) || row.reserved_memory_mib <= 0)
    throw Error('Manager reservation must separately admit TWO passive Node wrappers and memory');
  if (realpathSync(reservation) === realpathSync(v['budget-file'])) throw Error('Separate wrapper reservation required');
  return createHash('sha256').update(bytes).digest('hex');
}

export async function dispatch(args) {
  let child, interrupted, pinned;
  const forward = signal => {
    if (interrupted) return; // Repeated signals must not interrupt lease cleanup.
    interrupted = signal;
    // ChildProcess handle is invocation-owned and live; never signal saved PIDs.
    if (child && child.exitCode === null && child.signalCode === null) child.kill(signal);
  };
  const onInt = () => forward('SIGINT'), onTerm = () => forward('SIGTERM');
  process.on('SIGINT', onInt); process.on('SIGTERM', onTerm);
  const invoke = argv => new Promise((resolve, reject) => {
    checkPython(pinned);
    // Own session prevents terminal group signals reaching Python a second time
    // independently of our forwarder. Keep the handle referenced and await close.
    child = spawn(pinned.path, argv, {cwd: root, shell: false, detached: true, stdio: 'inherit'});
    child.once('error', err => reject(Error('Python 3 unavailable or could not launch: ' + err.message)));
    child.once('close', (code, signal) => { child = undefined; resolve(code === 0 && !signal); });
  });
  try {
    const v = options(args), reservationHash = preflight(v), started = Date.now() / 1000;
    pinned = pinPython(v['runtime-binding']);
    const runnerArgs = ['tools/test-runner/runner.py', 'run', '--root', root, '--mode', 'isolated'];
    for (const key of required.filter(k => !['wrapper-reservation', 'runtime-binding'].includes(k))) runnerArgs.push('--' + key, v[key]);
    if (interrupted) throw Error('Interrupted before launch');
    const succeeded = await invoke(runnerArgs);
    if (existsSync(v.output)) writeFileSync(path.join(v.output, 'npm-admission.json'), JSON.stringify({
      schema: 1, passive_outer_node_wrappers: 2, wrapper_reservation: v['wrapper-reservation'],
      wrapper_reservation_sha256: reservationHash, grant: v['slot-grant'],
      pinned_python: pinned,
      scope: 'Two passive outer Node wrappers separately reserved; runner RSS excludes both',
      coordinator_exit_zero: succeeded, interrupted: interrupted ?? null,
    }, null, 2) + '\n', {flag: 'wx'});
    checkPython(pinned);
    if (!succeeded || interrupted) throw Error('Coordinator failed or interrupted; evidence retained');
    const verified = await invoke(['tools/test-runner/verify-current.py',
      v.output, String(started), process.execPath, v['budget-file'], v['slot-grant'],
      v['wrapper-reservation'], reservationHash, v.timeout, v['admission-timeout'], v['rss-limit-mib'],
      pinned.path, pinned.sha256, pinned.binding, pinned.binding_sha256]);
    checkPython(pinned);
    if (!verified || interrupted) throw Error('Fresh strict full report verification failed; evidence retained');
    return 0;
  } catch (err) {
    console.error('FAIL CLOSED: ' + err.message);
    return interrupted === 'SIGINT' ? 130 : interrupted ? 143 : 1;
  } finally {
    process.removeListener('SIGINT', onInt); process.removeListener('SIGTERM', onTerm);
  }
}
