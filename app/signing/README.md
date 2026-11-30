# Signing key (R41)

`debug.keystore` signs every build (debug and release), on CI and on any computer,
so a new APK installs over the previous one and keeps your collection.

- Store and key password: `android`, alias `androiddebugkey` (the standard Android debug values).
- This key is committed on purpose for the class project. Don't use it for a Play Store release:
  make a private upload key for that and keep it out of the repo.
