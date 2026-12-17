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
