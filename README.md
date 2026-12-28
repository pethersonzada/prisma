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
