# Optional release signing

The workflow always builds and uploads a debug APK. It also runs the R8/shrinking release build. A signed release APK is uploaded only when all four repository secrets exist.

1. Use the **same release keystore that signed the APK already installed on your phone**. Do not generate a replacement keystore for an update.
2. Base64-encode the keystore file:
   - Linux/macOS: `base64 -w 0 release-key.jks` (on macOS, use `base64 release-key.jks | tr -d '\n'`).
3. Open the GitHub repository, then **Settings → Secrets and variables → Actions → New repository secret**.
4. Add these repository secrets:
   - `KEYSTORE_BASE64`: the base64 text from step 2.
   - `KEYSTORE_PASSWORD`: keystore password.
   - `KEY_ALIAS`: the signing key alias.
   - `KEY_PASSWORD`: key password.
5. Push or update a pull request targeting `main`. The workflow decodes the keystore into the runner's temporary directory, builds the signed release, and uploads `vision-craft-studio-release`.

Never commit a `.jks` / `.keystore` file or any password to Git. Keep a secure offline backup of the keystore. If the signing certificate does not match the installed app, Android will reject an in-place update; do not uninstall the installed app to work around that mismatch.
