# signing/rta-debug.keystore

The **debug** signing key for RTA's CI builds (`assemble*Debug`). It is committed on purpose: every CI build
must be signed with the same key, or Android refuses to install a new APK over the previous one (the user would
have to uninstall first and lose their data). Passwords are the Android debug defaults (`android`).

This key only signs debug builds (package `com.rta.app.debug`). Release builds use the private key from
`keystore.properties`, which is never committed. Do not use this key for anything you publish as a release.
