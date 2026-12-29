# XWatch XS-1

Aplicativo Android experimental em Kotlin para investigar o Bluetooth BLE do XWatch Prisma XS-1 e distribuir atualizações do próprio aplicativo.

## Planejamento

- Atualizações do APK por GitHub Releases públicas: estável (`vX.Y.Z`) e experimental (`vX.Y.Z-beta.N`).
- Consulta e download públicos, sem token; instalação com confirmação do Android.
- Diagnóstico BLE, serviços GATT e exportação de registros com proteção de dados pessoais.
- Nenhuma operação de gravação de firmware do relógio nesta fase.

## Segurança

Não publicar tokens, chaves de assinatura, capturas sensíveis ou firmware proprietário. Releases manuais, sem commits automatizados.

## Diagnóstico e investigação

- [Procedimento de diagnóstico BLE](docs/diagnostico-ble.md)
- [Plano de investigação de firmware e bootloader](docs/investigacao-firmware.md)

O diagnóstico atual lista serviços e características GATT sem executar escrita. A identificação do SoC e um método de recuperação ainda dependem de evidências do relógio físico. Não iniciar alterações de bootloader nesta fase.


## Evidência física da versão 0.1.0-beta.4 (28/12/2026)

Sessão fornecida pelo testador: busca BLE concluída, conexão GATT estabelecida, quatro serviços encontrados (`0x1800`, `0x1801`, `0x180F`, `0x0AF0`) e leitura autorizada de nome GAP, aparência GAP `0x0000` e bateria informada como 100%. Desconexão com código 0. Nenhuma característica proprietária foi lida ou escrita nessa sessão. O log não comprova autenticação no protocolo proprietário, estabilidade em múltiplas sessões, reconexão nem identificação do chipset.

## Pré-requisitos de publicação manual

O workflow `Publicar Android` exige os segredos `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` e `XWATCH_RELEASE_TOKEN`. O segredo `XWATCH_SIGNING_CERT_SHA256` é opcional na implementação atual.

O último segredo contém **somente os 64 dígitos hexadecimais do SHA-256 do certificado de assinatura confiável**, extraído de um APK já autenticado como legítimo. Não use o SHA-256 do arquivo APK: é outro valor. Para consultar o certificado de um APK confiável, use `apksigner verify --print-certs arquivo.apk` e confira a linha `certificate SHA-256 digest`. Compare a origem do APK antes de confiar nesse resultado.

Quando configurado em Settings > Secrets and variables > Actions > Repository secrets, o workflow falha se esse segredo for inválido ou diferente do certificado usado no APK candidato. Na ausência dele, a comparação de continuidade com todos os APKs anteriormente publicados permanece obrigatória; o checklist exige sua configuração antes da próxima publicação. Também compara certificados e `versionCode` com os APKs de releases anteriores. Não execute o workflow sem verificar previamente a identidade da chave e a progressão de versão: seu acionamento manual **publica uma release** após as validações.
