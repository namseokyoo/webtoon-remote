# Release APK rebuild task

Rebuild the current personal app as a separately identifiable **release-signed** APK while preserving the existing debug artifact.

- Do not remove or overwrite `artifacts/webtoon-remote-debug.apk`.
- Produce `artifacts/webtoon-remote-release.apk` from the current source.
- Release artifact must have the same package and app behavior, but `debuggable=false`, no debug signer, and a higher version (use versionCode 2 / versionName 0.1.1 unless the existing project requires an equivalent explicit release identity).
- Use a newly generated persistent local RSA-2048 release keystore. Keep the keystore and its password only under a clearly named ignored `signing/` directory; chmod private files, never print the password, never commit or upload either file. Add the ignore rule and document that uninstalling the blocked debug build may be required because the certificate changes.
- Add or update a workspace-local offline release build script without breaking the existing debug build script. It must compile the current sources, run the existing 9 JVM tests, package resources, DEX, zipalign, release-sign, verify signature, and emit reproducible evidence.
- Run standalone lint if possible; preserve the Gradle sandbox-socket limitation honestly if Gradle still cannot start.
- Verify the final release APK with apksigner v2/v3, zipalign `-P 16`, aapt2 badging/manifest, archive integrity, and credential-pattern scan. Record size, SHA-256, certificate digest, commands, warnings, and blockers in `artifacts/BUILD-EVIDENCE-RELEASE.md`.
- Do not use ADB, do not install on a device, do not publish, and do not Git push.
- Finish with the actual APK artifact and a concise report of changed files and real command results, not a plan.
