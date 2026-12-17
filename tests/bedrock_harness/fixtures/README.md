# Failed42613 transport/output fixtures

`ready-warn-42613.txt` retains the exact timestamp/WARN/Scripting envelope and
READY JSON from root's failed stable BDS1.26.71.1 attempt42613. Its original
probe/source/runtime identity is retained. Tests supply that expected identity;
this archived emission is not a successful API smoke or CASE/END qualification.
Root diagnosis SHA256:
7a44302e0d5de6eff11f631d8a72af93a5ab4b3a2fd540666571781ac621b79d.

`packet-statistics-42613.txt` is the exact250-byte plain native counter output
archived with that failed attempt. SHA256:
14c7ef870177ee0dc734742dea5a8918e391e3286034eb1457b58db8ba2dda51.
The text `-nan%` is hashed as raw bytes, never parsed as JSON or API evidence.
Marker JSON must still reject NaN/Infinity. No player/credential data is present.

Actual failed packet SHA256:
79584e2d5559aefa96c1c9b5e66418b93f84a5f771139125d338ea7644deb54b.
All original attempts remain unchanged; these small tracked copies are reusable
regressions, never a retry, engine input or native acceptance report.

# Failed56072 single-NUL framing fixtures

`capacity56072-nul-case-start.bin` is the exact441-byte captured stdout line43,
excluding LF, INCLUDING byte0. SHA256:
a4c9bfe65139cbf60e8f320df58cb26fcdcd9d39d02517e6f8d097b156b654a0.
`capacity56072-capacity-end.bin` is its preceding complete6710-byte capacity
CASE_END, also excluding LF. SHA256:
ad1481650e2e8e5a4cae4a0e605cbda17ac0c10ae83702ec51797a196380e889.
The JSON manifest pins the full failed stdout hash/length and NUL offset10697.
Original stdout SHA256:
5880078cf590c29cc42b02f846d49c0e9b2dbb8e1220edcf5c10ef4d493508e0.

The fake supervisor sequence reuses these two lines between synthetic offline
READY/case/terminal records. That tests transport/cleanup only; it NEVER repairs
or splices the old engine log into a pass. Dedicated_Server.txt later staging/END
is not stdout qualification. Failed56072 remains FAILED/clean_stop_waitedfalse.
No JavaScript-error/multiline/size-limit cause or NUL-emission threshold is known.
