# Third-party software

CharbsPhoto source and artwork are MIT licensed. Dependencies retain their own terms.

| Component | License and source |
| --- | --- |
| jcifs-ng 2.1.10 | [LGPL 2.1 or later](licenses/LGPL-2.1.txt). Copyright Michael B. Allen and jcifs contributors. [Original source archive](https://repo.maven.apache.org/maven2/eu/agno3/jcifs/jcifs-ng/2.1.10/jcifs-ng-2.1.10-sources.jar) |
| Bouncy Castle bcprov-jdk18on 1.80 | [Bouncy Castle license](licenses/BouncyCastle.txt) |
| SLF4J API and NOP 1.7.36 | [MIT](licenses/SLF4J.txt) |
| Gradle wrapper 9.2.1 (build only) | [Apache 2.0](https://github.com/gradle/gradle/blob/v9.2.1/LICENSE) |

The release includes the jcifs-ng source archive alongside the APK. To rebuild with a modified client, run the documented debug build, replace build/libs/jcifs-ng-2.1.10.jar with your compiled version and run `bash package.sh` directly. Gradle's libraries task resets that directory. The build applies R8 to the app and libraries together. You may modify and debug the library and rebuild with your own signing key.
