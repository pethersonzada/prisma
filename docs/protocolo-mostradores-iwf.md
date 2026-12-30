# Mostradores IWF: contrato observado e limite do XS-1

Referências consultadas:
- [Toobur research: tela](https://github.com/d3nd3/toobur-veryfit-research/blob/main/docs/screen_payloads.md) e [formato](https://github.com/d3nd3/toobur-veryfit-research/blob/main/docs/iwf_format.md).
- [VeryLoad, especificação](https://github.com/coolsteel712/VeryLoad/blob/95b05cade9ac00970bbc72ec897ba4c4a14020e8/docs/PROTOCOL_SPEC.md), uploader, checksum e blocos FastLZ. GPL-3.0.
- [VeryEmulate, formato](https://github.com/VortexWatch/VeryEmulate/blob/main/docs/FORMAT_SPEC.md). GPL-3.0.
- Toobur research não apresentou LICENSE no caminho consultado. Reimplementação independente de formatos; nenhum código ou mostrador de terceiros incorporado.

## Evidência versus hipótese

O IDW26 usa serviço 0AF0, escrita 0AF6 e notificação 0AF7 para D1 e controle v3 de mostradores. 0AF1/0AF2 não participaram daquela captura. O A200 apresenta os mesmos canais, mas recusou D1 02 (status 09, offset zero); o código antigo não declarava D1 08. Isso não prova que adicionar a declaração resolva a incompatibilidade. VeryLoad demonstra instalação em IDW20 e documenta captura IDW26. Nenhuma destas evidências identifica o MCU, resolução, geração Cloud Dial ou espaço do XS-1.

Ordem observada no IDW26:
1. D1 08 FF + tamanho original u32 LE + tipo 02 + nome ASCII terminado em .iwf.lz.
2. D1 01 FF + tamanho comprimido u32 LE + tipo 02 + mesmo nome.
3. D1 05 + tamanho do lote (10 no exemplo).
4. D1 02 00 + fragmento, até ATT MTU menos 6 bytes (177 para MTU 183); escrita sem resposta ATT. ACK D1 02 contém status, valor acumulado u32 LE e bytes recebidos u32 LE.
5. D1 03 + checksum u32 LE; ACK status 00. Algoritmo **não confirmado** na própria implementação VeryLoad; CRC32 é candidato, não evidência.
6. v3 0008 seleciona pelo nome sem .lz, payload operação e nome preenchido; CRC16 CCITT-FALSE sobre bytes após 33 e antes do CRC, comprimento total menos três. Não executar este comando neste estágio.

O IWF plano começa por iwf NUL, versão u16 LE e contagem u16 LE, seguidos de registros de 40 bytes (nome de 32, offset e tamanho u32 LE). iwf.json é JSON embutido, não um ZIP obrigatório. ZIP pode envolver um único IWF. RAW tem dimensões, RGB565 e possivelmente alpha/compressão por recurso. A200 usa TOC divergente, esquema JSON 2 e 120 x 240; o exemplo IDW26/IDW13 usa tabela plana, 240 x 284. Não são perfis intercambiáveis. .watch não está identificado como compatível. FastLZ em blocos com comprimento BE é descrito no VeryLoad; nível e tamanho efetivos no XS-1 não comprovados.

## Implementação local

IwfWatchfaceTransfer valida contêiner plano e ZIP unitário, limites, TOC, metadados e referências principais; tenta leitura de blocos FastLZ nível 1 com limites e rejeita formatos diferentes. D1 declaração, lote, chunks e ACK são funções puras para análise/testes; o CRC32 candidato serve apenas para comparação futura. Limite local 2 MiB não significa capacidade confirmada do relógio. A UI importa e inspeciona; não instala nem afirma compatibilidade. Não há ligação do motor D1 à sessão BLE, envio de firmware, OTA ou DFU.

## Próxima validação

1. Usar arquivo próprio produzido por CloudDialMake (não IWFmake), com perfil exato quando identificado; não instalar amostras IDW20/26 arbitrariamente.
2. Capturar uma troca de mostrador oficial no XS-1 conforme captura-mostradores-xs1.md. Guardar a captura de conexão/discovery, MTU, anúncio D1, bytes de dados e ACK final, sem divulgar dados pessoais.
3. Comparar tamanho e checksum final com bytes reconstruídos; identificar formato/versão, tamanho máximo, resolução e tipo de compressão. Testar parser offline com arquivo autorizado.
4. Só então habilitar transferência por confirmação explícita no XS-1; não reutilizar comandos OTA. VeryLoad descreve recuperação por carregador + VeryFit > Photo Watch Face > Overwrite, mas isso não é garantia de recuperação no XS-1.
