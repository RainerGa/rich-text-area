# Fork builds and releases

This repository publishes GitHub releases for the RainerGa fork. It does not
deploy fork versions to Gluon's Maven Central namespace.

Use JDK 25. JavaFX is pinned to 25.0.4. The Noto dependency and integration tests
come from Mardexas commit `cc3ed08826ba43f7bdb912ddeaddd1fa2885535b`:

```sh
git clone https://github.com/RainerGa/Mardexas.git integration
git -C integration checkout cc3ed08826ba43f7bdb912ddeaddd1fa2885535b
mvn -B -ntp -f integration/emoji-noto/pom.xml install
mvn -B -ntp -f rta/pom.xml -Pfork-tests -Dmaven.source.skip=false -Dmaven.javadoc.skip=false install
mvn -B -ntp -f samples/pom.xml verify
python3 scripts/prepare_integration_tests.py integration
mvn -B -ntp -f integration/pom.xml -Drichtextarea.version=3.10-RG verify
python3 -B -m unittest discover -s scripts -p 'test_*.py'
python3 scripts/release_bundle.py --emoji integration/emoji-noto
```

Do not initialize the integration checkout's submodule: the editor must use the
newly installed library rather than rebuild its older pinned revision.

The `fork-tests` profile runs model, command, table and JavaFX regressions for
the current API. The default build skips tests for embedding in Mardexas.
The compiler includes the compatible upstream tests and the fork's current
regressions. Older GUI and model tests for other API revisions remain outside
the profile. The pinned editor suite checks the integration separately.

Run `mvn -B -ntp -f rta/pom.xml -Pfork-tests clean verify` for a fresh library
measurement. JaCoCo combines all test forks and requires more than 90% line
coverage across the entire `rta` module. Open `rta/target/site/jacoco/index.html`
for line and branch coverage and `rta/target/surefire-reports/` for test results.
The library report includes both unit and JavaFX tests. The examples and the
separate editor suite are outside its scope. CI retains both reports per OS.

Library-owned GUI tests use one fresh JVM per class, with 64 MiB initial heap,
768 MiB maximum heap, 128 MiB direct memory and two visible processors. JUnit
execution is sequential. The integration preparation script applies the same
limits and private JavaFX cache/preferences/configuration paths to the pinned
suite without changing test sources, assertions, coverage rules or dependencies.

Create a dedicated `release/<version>` branch from the verified current remote
base before changing sources. Push this branch to run the Linux/Windows matrix.
After review and successful checks, merge it into `main` and verify the exact
main commit before tagging. Preserve the release branch for traceability.

Update all three POMs and the samples' parent version together. Add release notes
under `releases/<version>.md`. Push `main`, inspect its Build run, then push an
annotated tag matching the version exactly. The tag's Release workflow requires
a successful two-platform `main` push build (Linux and Windows)
for that exact commit, downloads
its retained assets and verifies every SHA-256 checksum before publishing.
It never uses a different commit's artifacts or a pull-request build. If the
main build failed or its artifacts expired, publication fails. Rerun that
commit's main push build before retrying the release. A dispatch on a tag retries
publication; a branch dispatch does not publish. No Sonatype or GPG secrets are
required.

Release assets include library, sources and Javadoc JARs, both Maven POMs, the
required `emoji-noto` JAR, a dependency/source bundle and SHA-256 checksums.
To consume the bundle, extract it and add its `repository/` directory as a local
Maven repository, or install the two binary JARs with their POMs using
`mvn install:install-file -Dfile=<jar> -DpomFile=<pom>`. Install emoji-noto first.
JavaFX remains an external, platform-specific dependency supplied by the host.
