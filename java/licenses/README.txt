Living Villages Java blueprint interpreter dependencies

Pinned Maven Central artifacts, version 24.2.2, original unmodified nested JARs:
org.graalvm.polyglot:polyglot
org.graalvm.js:js-language
org.graalvm.regex:regex
org.graalvm.truffle:truffle-api
org.graalvm.sdk:collections
org.graalvm.sdk:nativeimage
org.graalvm.sdk:word
org.graalvm.shadowed:icu4j
org.graalvm.shadowed:xz

Their declared licenses are UPL 1.0; js-language additionally declares MIT,
and icu4j declares the Unicode/ICU license. The engine-only graph intentionally
excludes the optional optimizing/native Truffle runtime. No Oracle commercial
runtime is included. Original notices and third-party notices accompany this
file. The upstream GraalJS third-party file also lists optional upstream tools
that are not distributed in this mod.

Exact upstream notice provenance:
https://github.com/oracle/graaljs/blob/vm-24.2.2/LICENSE
https://github.com/oracle/graaljs/blob/vm-24.2.2/3rd_party_licenses.txt
https://github.com/oracle/graal/blob/vm-24.2.2/truffle/LICENSE.md
https://github.com/unicode-org/icu/blob/release-76-1/LICENSE

Artifact POMs and corresponding source JARs are available next to each binary:
https://repo.maven.apache.org/maven2/org/graalvm/
https://github.com/oracle/graaljs/tree/vm-24.2.2
https://github.com/oracle/graal/tree/vm-24.2.2

The build includes these original JARs separately through Fabric Loom's nested
JAR mechanism, including every transitive dependency explicitly. No player-side
download, Node installation, GraalVM JDK or architecture-specific library is
required by this Java-only interpreter. Graphical Mac execution is not verified.
