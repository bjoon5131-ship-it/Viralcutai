# Build ViralCut AI using only an Android phone

You do not need Android Studio on your phone. GitHub Actions can build the APK on a cloud runner.

## Steps
1. In Chrome on your phone, open https://github.com and sign in (or create a GitHub account).
2. Create a **new repository** named `ViralCutAI`. For a private personal project, choose **Private**.
3. Open the new repository, choose **Add file → Upload files**.
4. Extract this ZIP on your phone first, then upload the *contents inside the `ViralCutAI` folder* (including the hidden `.github` folder). If the mobile browser does not show hidden `.github`, use GitHub's web editor to create `.github/workflows/build-apk.yml` and paste the contents from this ZIP's workflow file.
5. Commit the files to the `main` branch. The workflow should start automatically after the commit.
6. In the repository, open **Actions → Build ViralCut AI APK**. Wait for the run to finish successfully.
7. Open the completed run, scroll to **Artifacts**, and download `ViralCutAI-debug-apk`. Extract it on your phone.
8. Tap `app-debug.apk` to install. Android may ask you to allow installs from your browser or file manager; only allow this for the APK you built from your own repository.

## If the workflow does not start
Open **Actions** and enable workflows for the repository. Then choose **Build ViralCut AI APK → Run workflow**.

## Important
- This is an unsigned debug APK for personal testing, not a Play Store release.
- Keep your Gemini API key private. Enter it inside the app; never put it in the GitHub repository or workflow file.
- Cloud build minutes and GitHub account limits may apply.
- This MVP exports the selected source clip and creates separate WAV narration and SRT caption files. It does not yet combine narration into the MP4 or render animated captions, SFX, transitions, or smart 9:16 reframing.
