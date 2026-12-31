# Aborgue TTS

Motor de voz offline para Android, derivado do [Supertonic para Android](https://github.com/DevGitPit/supertonic-android). A síntese roda no telefone. O app configura o serviço de voz do Android e permite testar frases e ajustar vozes.

## Configuração

1. Em **Setup**, escolha um idioma e instale um modelo. O primeiro modelo disponível para o idioma é usado automaticamente quando não há uma preferência válida.
2. Em **Test**, escolha uma voz e ouça uma frase. Para trocar o motor desse idioma, toque em **Use for**. O idioma também fica salvo como preferência do serviço.
3. Em **Tune**, ajuste a velocidade, as pausas e os controles específicos. As mudanças na voz ativa valem para as próximas solicitações do Android. O dicionário e os tempos personalizados de pontuação são compartilhados.
4. Em **Setup → Android TTS settings**, selecione Aborgue como mecanismo preferido.

## Modelos

Em **Setup**, escolha o idioma e o motor e toque em **Download**. O app baixa, verifica e instala os arquivos antes de abrir **Test**. Mantenha o app aberto durante a transferência. Os pesos ficam fora do APK.

| Motor | Download pelo app |
| --- | --- |
| Supertonic 1, 2 e 3 | Direto. O v3 inclui os estilos Expressive Lite. |
| [NeuTTS Mini 1](https://huggingface.co/neuphonic/neutts-mini-1) | Pacote Q8 com codificador de voz e dicionário japonês. Requer acesso no Hugging Face. |
| [Gradium Phonon](https://github.com/gradium-ai/xn-ptts#model-setup) | 31m público em inglês. 40m nos outros idiomas, com acesso no Hugging Face. |
| [Pocket TTS](https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine#language-packs) | Pacotes FP32 para português, inglês, alemão, espanhol, italiano e polonês. Francês e holandês exigem um ZIP compatível. |

Para os modelos restritos, toque em **Open model terms**, aceite os termos na conta do Hugging Face com acesso ao modelo. Em **Add Hugging Face token**, cole um [token de leitura](https://huggingface.co/settings/tokens) e toque em **Save** uma vez. O app guarda o token criptografado no aparelho e o reutiliza nos modelos restritos. Para trocar ou apagar, use **Setup → Manage Hugging Face token**. Para arquivos que você já possui, use **Import local files**. O Pocket exige ZIP com manifest.json, models/ e WAV em voices/. Para Mini ou Phonon, use um ZIP com os arquivos na raiz ou selecione os arquivos juntos.

## Criar uma voz

Em **Test → Create a voice**, confirme que pode usar a voz. Importe um áudio ou grave de 3 a 15 segundos em ambiente silencioso. Prefira 5 a 8 segundos com uma pessoa falando. No Mini, transcreva o trecho exatamente. Dê um nome e toque em **Save and select**. Use **Play** para ouvir uma frase diferente. **Delete voice** exclui a voz selecionada. A remoção de um pacote também apaga as vozes criadas nele.

## Build ARM64

Use JDK 17, Android SDK 37, NDK r29, CMake, Rust estável e o alvo aarch64-linux-android. Configure ANDROID_HOME e ANDROID_NDK_HOME. A preparação baixa fontes em revisões fixas e compila as bibliotecas para o telefone. Sem essa etapa, apenas Supertonic estará disponível em um checkout limpo. Consulte .github/workflows/prosody-ci.yml para o preparo do Rust e do linker.

```sh
bash scripts/android-engines.sh
./gradlew testDebugUnitTest assembleDebug -PrustTargets=arm64
```

O script usa o [runtime NeuTTS](https://github.com/neuphonic/neutts), [xn-ptts](https://github.com/gradium-ai/xn-ptts) e [Pocket TTS Android Engine](https://github.com/The-unknown-Shadowman/PocketTTS-Android-Engine). Os avisos acompanham a compilação. Pocket usa a ABI ONNX 1.20 com o runtime 1.31 do app. Verifique essa combinação nos aparelhos de destino antes de distribuir.

## Validação em aparelho

Teste a instalação limpa e a atualização com Supertonic já instalado. Em modo avião, compare a prévia com o serviço Android para português e inglês. Troque de modelo em apenas um idioma. Interrompa uma frase longa, retome e reinicie o processo. Verifique a gravação, a recusa da permissão, a importação de áudio, a exclusão da voz e a troca de vozes entre solicitações. Confirme que não há criação de voz em Supertonic, Phonon ou Mini sem encoder.
