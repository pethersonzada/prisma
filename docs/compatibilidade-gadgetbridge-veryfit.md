# Compatibilidade com Gadgetbridge VeryFit

Referência: [gadgetbridge-veryfit](https://github.com/d3nd3/gadgetbridge-veryfit) (branch master, AGPL-3.0).
A documentação e as capturas que o fork referencia, mas não inclui na árvore consultada,
estão em [toobur-veryfit-research](https://github.com/d3nd3/toobur-veryfit-research) (main).
Foram examinados README_TOOBUR.md, HUMANS.md, TooburSupport, TooburCoordinator,
ID115Constants, TooburV3FetchHealthOperation, TooburV3HealthSync e TooburV3HrPackets;
no repositório de pesquisa, TOOBUR.md, LATEST_SYNC_PARSING.md (§11), toobur-hr-csv.html
e os três logcats solicitados. Nenhum código, fixture ou dado de usuário desses projetos foi copiado.
A implementação Kotlin usa apenas fatos do protocolo; não incorpora classes Java, banco,
recursos, scripts, dependências ou interface do Gadgetbridge.

## Comparação

- Já existe no XS-1: busca manual, GATT, reconexão explícita, histórico de diagnóstico,
  análise btsnoop por conexão, leituras SIG e quatro GET IDO. Somente GET 02 01
  respondeu no relógio físico até aqui.
- Adaptação imediata: dois canais de notificação confirmados por CCCD; GET normal
  em 0AF6; validação de serviço 0AF0 e propriedades em vez de nome;
  bateria 02 05 (tipo, tensão LE de 16 bits em mV, estado e nível);
  atividade instantânea 02 A0 (quatro campos LE de 32 bits e último HR).
  Exibir GATT e IDO separadamente porque já divergiram no XS-1.
  Valores desconhecidos não são convertidos em estado normal ou valores válidos.
- Não importar coordenadores por nome, armazenamento, gráficos, CSV, widgets,
  agendamento automático, drivers de outros fabricantes ou preferências do fork.
  O atraso de conexão OEM (opt-in, relacionado sobretudo a ColorOS) não deve
  ser aplicado globalmente ao Edge 60 Neo sem evidência de falha semelhante.
- A identificação IDO por serviço é uma hipótese de família de protocolo, não
  demonstra fabricante do chip, modelo exato ou estado de vínculo.

## Protocolo v3: evidência e limites

O fork usa canal bulk (0AF1 escrita / 0AF2 notificação) para histórico,
com prefixo de fragmento 0x33 e cabeçalho DA AD DA AD. O comprimento LE
da mensagem é indicado nos bytes 6–7 do primeiro fragmento; o prefixo
0x33 não integra os bytes reagrupados. CRC e sequência precisam ser verificados
antes de interpretar dados. Os logs de pesquisa mostram totais de 303
(get_sync_health_v3), 731 (reinstall_app_bind_full) e 1021 (sync_example),
referentes a sessões de outro modelo, não ao XS-1.

O fluxo é consulta de tamanhos 0x05, seguida de 0x04 por tipo com início e fim,
respectivamente SpO2, pressão/stress, HR, atividade, natação, sono e esporte
(tipos 01, 02, 03, 04, 06, 07 e 08). O total agregado não garante que um
tipo permaneceu inalterado: offsets devem ser separados por dispositivo e tipo,
com atualização apenas após recepção completa e persistência bem-sucedida.
Há semânticas diferentes para histórico diário e contadores. Não portar
a otimização de pular histórico somente por total agregado nem implementar
offsets a partir de uma captura de outro modelo. O fork não comprova persistência
completa de todos esses tipos.

O README e a seção 11 divergem da implementação HR: TooburSupport e
TooburV3HrPackets mostram comando 0x09 no canal normal 0AF6, com ACK em
0AF2; o HTML também usa 0AF6. O fallback clássico 03 25, raise-to-wake
03 28, hora, restart e bind/unbind alteram estado. A documentação não é
confirmação de compatibilidade do XS-1. Não copiar bytes de bind nem executar
automaticamente comandos de configuração; não inferir que GATT conectado
é pareamento de aplicativo. A etapa de histórico v3 depende de confirmação
do formato e das respostas do XS-1, seguida de parser, reagrupamento, CRC,
sequência, limites, testes e gravação transacional antes de habilitar sync.

## Validação física proposta

1. Conectar e verificar indicação dos canais normal e bulk.
2. Ler dados básicos, consultar identificação, bateria detalhada e atividade
   instantânea separadamente. Confirmar ACK, canal da notificação e valores
   exibidos; preservar origem GATT/IDO. Consultas 02 02/07 continuam HEX.
3. Testar desconexão, timeout e reconexão manual. Cada consulta requer autorização.
   Se o relógio não responder, fechar a sessão para impedir que callbacks
   atrasados sejam atribuídos à próxima operação. O protocolo GET legado não
   tem identificador de transação para distinguir notificações repetidas.
4. Somente depois avaliar histórico v3, vínculo manual legítimo e configurações
   do dispositivo. Não há comprovação de que a tela QR sairá nesta versão.

Dados de atividade podem ser sensíveis. A consulta é explicitamente manual;
o resumo fica na sessão e os registros do diagnóstico seguem a política
existente de exportação. Não compartilhar logs de saúde sem revisão.
