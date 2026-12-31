# Aborgue TTS privacy

Synthesis runs on the device. Aborgue uses the internet to download model files. Opening a model source opens the browser. The build script disables the NeuTTS reporting provider. Aborgue has no desktop inference bridge.

Android supplies text to the engine. A client using the selected language receives synthesized audio in the active voice, including a custom voice if selected. Clients receive a language profile rather than the list of private references.

Recording asks for microphone permission. File import uses Android’s picker. Use only your own voice or one you have permission to use. Raw recording buffers are temporary. Mini saves an encoded voice and the transcript. Pocket saves a WAV and may cache voice features. They are kept in app-private storage excluded from backup. Deleting a voice removes its saved reference and associated voice cache. Deleting a model removes its voices. Files selected from another app remain at their original location.

The pronunciation dictionary stays on the device unless you export it using the share sheet. Existing reader files from prior versions are not automatically erased by this update.

Aborgue stores your Hugging Face read token encrypted on this device using Android Keystore. It sends the token only to huggingface.co for restricted downloads. Use Setup → Manage Hugging Face token to replace or remove it. Removing the local copy does not revoke the token on Hugging Face.
