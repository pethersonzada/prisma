# Prisma

<img src="docs/assets/xwatch-logo-fundo-aco.webp" width="140" alt="Prisma em tema escuro"/> <img src="docs/assets/xwatch-logo-fundo-titanio.webp" width="140" alt="Prisma em tema claro"/>

Identidade visual Prisma: losango em aço escuro e titânio, com vermelho Leica nas ações do app. O aplicativo acompanha o tema do Android. [Prévia da área segura dos ícones](docs/assets/launcher-safe-zone.png).

Aplicativo Android independente em Kotlin para conectar, sincronizar e investigar o Bluetooth BLE do relógio XWatch Prisma XS-1.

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

O workflow `Publicar Android` exige os segredos `PRISMA_ANDROID_KEYSTORE_BASE64`, `PRISMA_ANDROID_KEYSTORE_PASSWORD`, `PRISMA_ANDROID_KEY_ALIAS`, `PRISMA_ANDROID_KEY_PASSWORD` e `PRISMA_RELEASE_TOKEN`. A variável pública `PRISMA_ANDROID_CERT_SHA256` é opcional na implementação atual.

O último segredo contém **somente os 64 dígitos hexadecimais do SHA-256 do certificado de assinatura confiável**, extraído de um APK já autenticado como legítimo. Não use o SHA-256 do arquivo APK: é outro valor. Para consultar o certificado de um APK confiável, use `apksigner verify --print-certs arquivo.apk` e confira a linha `certificate SHA-256 digest`. Compare a origem do APK antes de confiar nesse resultado.

Quando configurado em Settings > Secrets and variables > Actions > Repository secrets, o workflow falha se esse segredo for inválido ou diferente do certificado usado no APK candidato. Na ausência dele, a comparação de continuidade com todos os APKs anteriormente publicados permanece obrigatória; o checklist exige sua configuração antes da próxima publicação. Também compara certificados e `versionCode` com os APKs de releases anteriores. Não execute o workflow sem verificar previamente a identidade da chave e a progressão de versão: seu acionamento manual **publica uma release** após as validações.


## Procedimento de publicação Android

**Canal:** [Publicar Android](https://github.com/pethersonzada/prisma/actions/workflows/release.yml), acionamento manual na `main`. `experimental` usa `X.Y.Z-beta.N` e gera pré-release; `stable` usa `X.Y.Z`. A publicação do **aplicativo Android** não autoriza gravação de firmware no relógio.

**Pré-requisitos:** código aprovado; `version_name` inédita; `version_code` inteiro estritamente maior que todos os APKs anteriores; segredos `PRISMA_ANDROID_KEYSTORE_BASE64`, `PRISMA_ANDROID_KEYSTORE_PASSWORD`, `PRISMA_ANDROID_KEY_ALIAS`, `PRISMA_ANDROID_KEY_PASSWORD`, `PRISMA_RELEASE_TOKEN` pertencente a `pethersonzada` e preferencialmente `PRISMA_ANDROID_CERT_SHA256` extraído de APK confiável. Preservar a chave de assinatura original.

**Passos:** em Actions, selecionar **Run workflow** na `main`, informar `confirmation=PUBLICAR`, versão sem prefixo `v`, código, canal e `approved_sha` (SHA completo do commit aprovado). O workflow verifica origem, tags existentes, executa testes e lint, compila APK assinado, valida pacote `br.com.xwatch.xs1`, certificado e histórico de `versionCode`, gera `SHA256SUMS.txt` e publica em [Releases](https://github.com/pethersonzada/prisma/releases). Depois, conferir tipo de release, arquivos e checksum, instalar em aparelho de teste e validar BLE somente com operações autorizadas.

**Falhas:** verificar logs e se tag/release já existem antes de reexecutar; nunca sobrescrever tags, trocar certificado, reduzir `versionCode` ou forçar atualização de firmware. Uma publicação anterior não é desfeita automaticamente. Alterações no pipeline passam por PR; commits devem ter autor e committer `pethersonzada`, sem bots.

## Interoperabilidade IDO/VeryFit

[Comparação com o Gadgetbridge VeryFit e plano de validação no XS-1](docs/compatibilidade-gadgetbridge-veryfit.md).
As consultas IDO informativas são autorizadas individualmente e as interpretações
de bateria detalhada e atividade são experimentais até homologação no relógio.

[Validação física de bind, saída do QR e sincronização de horário](docs/validacao-entrada-xs1.md).
As ações são manuais e experimentais; o contrato v3 está documentado, sem envio de histórico.


### Recuperação de credenciais

A chave Android é permanente e independente das demais aplicações. O cofre privado do proprietário deve conter o keystore original, alias, senhas, SHA-256 do certificado e referência ao token de release. O GitHub armazena os quatro secrets de assinatura, mas não oferece leitura de seus valores por API. Não gerar nova chave nem apagar secrets enquanto a recuperação não estiver validada. Tokens revogáveis são reemitidos pelo proprietário com o menor escopo e guardados antes do cadastro. Nunca colocar valores no Git. Testar restauração do keystore com `keytool -list -v` e comparar o certificado de um APK oficial com `apksigner verify --print-certs`.

Para iniciar uma publicação autorizada: `gh workflow run release.yml --ref main -f confirmation=PUBLICAR -f channel=experimental -f version_name=<versao> -f version_code=<codigo> -f approved_sha=<sha-completo>`. Substitua todos os campos e confirme o CI do mesmo SHA; a chamada publica de verdade. O APK continua distribuído por GitHub Releases público.

## Credenciais e continuidade de publicação

Consulte [o procedimento de credenciais e recuperação](docs/credenciais-e-publicacao.md) e [AGENTS.md](AGENTS.md) antes de publicar ou migrar nomes de Secrets/Variables. Referências legadas permanecem compatíveis durante a transição. Nenhuma troca de chave ou remoção de credenciais faz parte da padronização de nomes.
