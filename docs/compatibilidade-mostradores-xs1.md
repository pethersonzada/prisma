# Compatibilidade de mostradores no XS-1

## Estado de evidência

O comando informativo IDO `02 02` pode ser enviado pela tela Mostradores. A resposta hexadecimal é registrada no diagnóstico avançado. O comando `02 07` já existe como consulta informativa no aplicativo. Nenhum bit dessas respostas foi confirmado como capacidade de transferência IWF no XS-1.

A identificação `02 01` pode retornar deviceId `0x1EB0` na unidade observada. Esse identificador não estabelece equivalência com IDW13, IDW20 ou IDW26. Resolução de tela igual também não identifica formato de pacote nem versão de Cloud Dial.

## Critérios para habilitar Enviar

1. Identificação verificável do perfil de mostrador, incluindo resolução, formato e versão do protocolo.
2. Sequência de negociação, canal GATT, ACK, tamanho de fragmentos, checksum e finalização observados no XS-1 ou em documentação pública inequívoca do mesmo hardware.
3. Procedimento de recuperação comprovado para a unidade antes de gravar dados.
4. Testes de parser, transferência simulada e interrupção; homologação física explícita.

Até então, a importação e a prévia permanecem locais. O framing D1 de referência IDW26 em `IwfWatchfaceTransfer.kt` não é conectado ao BLE. Não experimentar escrita de IWF ou OTA com opcodes presumidos.

## Referências externas a confrontar

- https://github.com/coolsteel712/VeryLoad
- https://github.com/VortexWatch/VeryEmulate
- https://github.com/d3nd3/toobur-veryfit-research

As implementações desses projetos são referências de pesquisa; não comprovam compatibilidade XS-1 e suas licenças devem ser respeitadas.
