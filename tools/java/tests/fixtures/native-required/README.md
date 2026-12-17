# Fabric XML compatibility fixtures

These are small sanitized selections from the archived Farmer15930 report,
SHA-256 `62bd9ee13c560d6cecd35156170cb157ab97d460574ed3fab3acdfe915fe8c5f`,
identified by the independent Tool250 compatibility review packet,
SHA-256 `cb99ed59ab73a6105689b328c3c758723d35c42bfc51add0399cee79ee9d3a1d`.
The archived report was read only; no Native/Gradle execution was performed.

`fabric-empty-success.xml` retains two successful CustodyGameTests case elements
with their actual names, template classname and timings. It is a successful
**subset fixture**, not evidence that the original native run passed.
`fabric-empty-failed.xml` includes those cases and the actual
`villagegametests.farmerusesrealseedswaterandhoe` failure. Only the coordinate prefix
was removed from its failure message; `Farm needs clear loaded ground` and the
failure element remain. Both fixtures use the original attribute-free testsuite
shape, with XML formatting normalized for readability.

The duplicate fixture adds a second copy of one successful qualified identity.
The mismatch fixture changes its class qualifier to `unknown`. The ambiguity
fixture selects that original case unchanged; the test supplies two registered
Java classes with the same short class/method identity, requiring rejection.
These negative variants are deliberately altered test data, not native results.
The test's minimal temporary Java sources supply an independent source/registry
inventory for matching, without compiling or running any mechanic assertions.

In this runtime, `classname="fabric-gametest-api-v1:empty"` is a structure-template
identifier. The `name` attribute identifies the Java class and method. Supporting
the observed template never permits method-only matching, substring matching,
unknown classes, duplicate identities or unsuccessful results. Unit reports do
not use this Fabric template fallback.

The JUnit XML fixtures are sanitized complete FarmerPlanTest (2 cases) and
ServiceOrdersTest (9 cases) reports from the separately qualified Baker archive.
Original raw SHA-256 values:

- FarmerPlanTest: `70454dfce43eb43aec0cb54c33718e89ca86d10012f5193fb8486f82b1dce799`
- ServiceOrdersTest: `51530ac9111b0ce00e6c44f0f54ffc19fbdc30dd9df2c7ccf90f42c5a0cc3940`

Case names, Java classnames, durations, suite counts and successful status are
retained. Hostname/timestamp, properties and empty output sections are omitted.
The `.java.txt` files retain only the independently authored source declarations
needed to match those reports: no gameplay assertions are copied or executed.
Both actual injected methods have a fully qualified
`@org.junit.jupiter.api.io.TempDir java.nio.file.Path` parameter; JUnit displays
that signature as `method(Path)`. No-argument cases display `method()`.
These static fixture copies do not confer freshness on any archived native run.
The separate read-only original-report proof uses original paths, hashes and the
original native attempt's freshness bound, with unchanged-Java-source evidence.
