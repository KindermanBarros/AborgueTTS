# Assinatura do Aborgue TTS

O PC usa os arquivos privados em `~/.android/aborgue/`. Guarde uma cópia segura de `aborgue.p12` e de `password` fora do repositório. O alias é `aborgue` e o arquivo de senha contém uma única linha. Com a pasta presente, debug e release usam essa chave. Sem ela, o Gradle usa o debug padrão e gera o release sem assinatura.

Os workflows da branch usam os secrets `ABORGUE_KEYSTORE_BASE64` (PKCS12 em Base64) e `ABORGUE_PASSWORD`. O CI cria apenas uma cópia temporária da chave. Compare a impressão SHA-256 de `./gradlew :app:signingReport` com a de `apksigner verify --print-certs` antes de distribuir um APK.

Mantenha a mesma chave nas atualizações. Uma troca exige migração dos dados e reinstalação nos aparelhos com assinatura anterior.
