# SAF device/provider test matrix

This matrix is for physical Android devices and real \`DocumentsProvider\` implementations. Robolectric tests cover repository logic and a seekable file descriptor, but do not establish that every OEM/provider behaves the same way.

## Test record

For each run, record:

- Device model and Android version/API level.
- App version/commit.
- Storage location (internal, Downloads, removable SD card).
- Provider authority shown by the selected URI.
- File system/card type where relevant.
- Test result, observed behavior, and relevant logcat exception.

Do not infer provider behavior from another device or another authority.

## Selection and filtering

| Case | Action | Expected result |
|---|---|---|
| One MP3 | Select one \`.mp3\` document | One URI is retained and displayed in the selected count. |
| Multiple MP3 | Select several MP3 files | All accepted URIs are retained. |
| Mixed selection | Select MP3 and non-MP3 files together | Only files accepted by \`Mp3DocumentFilter\` are retained; skipped count is reported. |
| Standard MIME | Select \`.mp3\` with \`audio/mpeg\` or \`audio/mp3\` | Accepted. |
| Generic/missing MIME | Select \`.mp3\` with \`application/octet-stream\`, empty MIME or no MIME | Accepted. |
| Conflicting MIME | Select \`.mp3\` reported as \`audio/flac\` | Rejected. |
| Wrong extension | Select a non-\`.mp3\` file reported as \`audio/mpeg\` | Rejected. |

The picker intentionally requests \`*/*\` because providers can report generic or missing MIME metadata. The application performs the extension/MIME check after selection.

## Tree traversal

Run for internal storage, Downloads and removable SD card where available.

1. Select the storage root or a folder containing nested folders.
2. Scan and compare the reported total with the provider's visible MP3 files.
3. Confirm only the first 50 names are rendered in the preview while the total count remains accurate.
4. Include non-MP3 files, hidden files, empty folders and deeply nested folders.
5. Where possible, test a provider with restricted/inaccessible nested folders.

Expected behavior:

- Traversal is recursive and does not repeat already visited directory IDs.
- Only MP3 files accepted by the shared filter are returned.
- A query failure in a nested directory fails the listing; a partial result is not presented as complete.
- The UI displays an error rather than crashing.
- Cancellation is available while scanning. A provider blocked inside synchronous \`queryChildDocuments()\` may not return until its own operation completes; the app cannot force-stop that provider call.

## Persisted URI permissions and restart

1. Select several files and a tree.
2. Verify the app holds read persistable grants for the selected URIs.
3. Force-stop the app; then relaunch it. Also repeat after device reboot if practical.
4. Confirm the saved file count and folder selection are restored.
5. Scan the restored tree and verify that the provider still grants access.
6. Replace the selected files/tree and verify that grants no longer referenced by the app are released.
7. Revoke a grant externally (where possible) and verify that the app reports access failure and allows reselection.

A SharedPreferences unit test verifies URI serialization/restoration; only a real provider/device run can verify the provider's persisted-grant behavior across process death.

## File descriptor and random access

| Case | Action | Expected result |
|---|---|---|
| Seekable file | Open an MP3 through SAF in read mode | Descriptor opens; source reports the correct size. |
| Random reads | Read non-sequential ranges, including an empty range at EOF | Returned bytes match the source file. |
| Read-only | Confirm SAF source requests mode \`r\` | No write access is requested. |
| Close | Close the source, then attempt another read | Underlying descriptor is closed; subsequent read fails. |
| Non-seekable pipe/provider | Open a provider document backed by a pipe/non-seekable descriptor | Open is rejected as unsupported or I/O failure; descriptor is closed. Record the exact exception and provider. |

Robolectric's pipe descriptor does not reliably reproduce non-seekable behavior; this case must be performed on a real provider/device or a purpose-built instrumented provider.

## Rename capability and provider behavior

1. Test a document whose flags include \`FLAG_SUPPORTS_RENAME\`.
2. Test a read-only document without that flag.
3. Rename a file and record whether the provider changes the document ID/URI.
4. Record whether the provider normalizes the requested display name.
5. Test a conflicting destination name.
6. Test access denial, missing document and transient I/O failure.
7. Where applicable, record \`FLAG_DIR_SUPPORTS_CREATE\`, delete support and write support. The current repository does not implement create/delete; do not infer support from rename capability.

Expected behavior:

- Rename is attempted only when the document advertises rename support.
- The URI returned by \`renameDocument\` is retained.
- The refreshed provider display name is used when available; refresh failure after a successful rename must not turn success into failure.
- Unsupported operation, access denial and I/O failure remain distinguishable.
- Provider-specific name-conflict behavior is recorded; do not assume one portable exception.

## Minimum provider matrix

- [ ] Internal storage through the platform DocumentsUI provider.
- [ ] Downloads provider.
- [ ] Removable SD card provider (if the device has one).
- [ ] At least one OEM or third-party DocumentsProvider, if available.
- [ ] A non-seekable/pipe-backed provider or instrumented provider fixture.

A matrix row is complete only with device/API, provider authority, observed result and test evidence. A successful Robolectric run does not complete these physical-provider items.
