# Investigação de hardware e UI do XS-1

Estado: BLE e saída do QR Code confirmados pelo usuário. Identificadores de publicidade, UUIDs e respostas IDO não identificam conclusivamente o SoC nem o firmware. Nenhuma gravação, OTA ou DFU autorizada neste roteiro.

- [ ] Identificar chipset e revisão: inscrição legível na placa ou documentação do fabricante associada ao modelo exato; registrar fonte e confiança. Não deduzir pelo ID BLE 0x1EB0.
- [ ] Confirmar ISA/arquitetura, RAM e flash: datasheet do chip identificado e marcação de memória externa se houver.
- [ ] Medir resolução e proporção ativa do visor; fotografar e identificar controlador do display/touch por evidência, sem deduzir pela caixa.
- [ ] Identificar sensores, barramentos, pinagem e protocolos por documentação e inspeção não destrutiva.
- [ ] Identificar SO e formato de recursos gráficos/mostradores; observar metadados, documentação e tráfego legítimo.
- [ ] Identificar bootloader, mecanismo de integridade/assinatura e atualização por documentação autorizada. Não contornar proteções.
- [ ] Identificar SWD/UART/JTAG por documentação/inspeção; não ligar pinos de tensão ou executar comandos de escrita por tentativa.
- [ ] Comprovar procedimento de recuperação para o modelo/revisão exatos, antes de pensar em substituir firmware.
- [ ] Separar captura de mostrador de qualquer atualização de firmware. Seguir [captura de mostradores](captura-mostradores-xs1.md).
- [ ] Só após recuperação validada e autorização específica avaliar aplicação nativa alternativa e drivers. Nunca publicar chaves, firmware/dumps proprietários ou dados pessoais.

## Evidências de protocolo e limites

Fonte consultada: fork d3nd3/gadgetbridge-veryfit, revisão d331cfd, TooburSupport, ID115Constants, TooburV3HealthSync, TooburV3FetchHealthOperation, TooburV3HrParser e TooburV3DayMetricParser. Implementação Kotlin independente baseada nos campos e no comportamento documentado, sem reutilização de código AGPL. Os arquivos LATEST_SYNC_PARSING.md e packetdumps/logcat/sync_example.txt não estão na árvore desta revisão.

- Buscar relógio: 06 04 00/01. Alarme: 03 02, slot, estado, tipo, hora, minuto, dias e snooze. O primeiro slot é experimental; nunca sobrescrever outros slots automaticamente. ATT não comprova efeito.
- Localizar celular: a referência envia 03 26, status e timeout, mas não estabelece nesta revisão como reconhecer/confirmar o evento recebido no XS-1. Não implementado.
- Notificações: sem evidência suficiente de envelope de texto, codificação, limites e ACK nesta revisão. Não solicitar acesso a notificações antes de um transporte validado.
- Saúde 05: pedido de 137 bytes, sete pares tipo + offset u32, TX 0AF6 em partes de 20 bytes; resposta candidata 0AF2. 04: START/STOP, tipo, byte de modo e offset u16. A referência usa zero no START/STOP e apenas experimento de offset esportivo no pedido de tamanhos. Não deduzir equivalência entre esses offsets.
- O código de referência de RX retira o prefixo e usa a extensão informada diretamente; o código TX e logs anteriores de FC usam tamanho + 3. O pedido de 137 bytes declara 136, o de 19 declara 16. A sondagem aceita apenas um comprimento completo em uma dessas duas convenções, com sequência e CRC válidos; divergência resulta em erro ou timeout explícito. A reconstituição e decodificação de blocos 04 permanece offline até conferir uma captura real, incluindo tamanho, CRC, ordem, resposta STOP e unidade de offset. Nenhuma confirmação ATT ou resposta 05 avança offset.
- Parser 7003 aceita somente bloco de cabeçalho 25 bytes e pares delta-segundo/valor com contagem exata, data válida e faixa plausível. Outros formatos não são convertidos por heurística. Pressão/estresse é rótulo experimental, não pressão arterial confirmada.
- O analisador HCI agrega contagem/bytes/tamanho máximo por handle e opcode, separado por conexão e servidor. Cabeçalhos de saúde e controles são pistas; transferências volumosas não identificam OTA nem mostradores. Exportação de resumo não contém valores ATT, endereços ou chaves.

## Validação da rodada

1. Conecte, confirme vínculo físico se necessário; use Lembrar relógio já vinculado caso já tenha saído do QR em versão anterior; habilite reconexão com app aberto e provoque uma perda de alcance. Verifique até cinco tentativas e cancelamento por desconexão manual. Não há serviço em segundo plano nesta rodada.
2. Consulte atividade instantânea (opcionalmente ative Atualizar atividade ao conectar), troque de aba e volte, reinicie o app e confirme histórico local. Apague histórico se desejar.
3. Teste levantar pulso e FC. Reconecte para repetir o mesmo controle.
4. Consulte tamanho de saúde v3. Observe CRC/seq aceitos ou erro de formato explícito. Capture o btsnoop se houver erro ou para validar 04.
5. Teste Encontrar relógio e Parar localização. Teste alarme do primeiro slot somente se aceitar substituí-lo. Confira efeito físico.
6. Notificações ainda bloqueadas; não há listener ativo.
7. Escolha uma foto, proporção e cor no editor. A prévia é simulada; não representa resolução comprovada. Capture uma troca no VeryFit conforme roteiro, sem OTA.

## Rodada de produto: sessão e sincronização

- `BleSession` concentra GATT, timeouts e operações, com StateFlow imutável para a interface. `XWatchConnectionService` mantém a mesma instância com notificação persistente quando autorizado. A arquitetura não promete sobreviver a encerramento forçado ou restrições de bateria do fabricante; nenhuma reconexão/FGS é iniciada silenciosamente no boot.
- `HealthV3Pipeline` executa 05, START e STOP para FC, SpO₂, pressão/estresse e resumo esportivo; exige CRC, sequência, layout 7003 e STOP compatível. A referência não confirma a unidade do offset para XS-1; portanto o banco deduplica amostras, mas mantém offsets em zero. Atividade detalhada, sono e natação permanecem bloqueados; a consulta instantânea continua disponível. Falhas encerram a sessão para não misturar callbacks tardios. Capturas reais são necessárias para homologar STOP e unidade incremental.
- Acesso a notificações é opt-in; o envelope legado 05 03 foi identificado em SendNotificationOperation do ID115 (chunks de 16 bytes, índice 1-based e resposta correlacionada por índice). Há teste manual com texto sintético e encaminhamento só após confirmação física explícita, em sessão ativa e dispositivo lembrado. Filtro por aplicativo/tela/cooldown; nenhum texto privado é armazenado ou incluído no relatório. Não envia número de telefone. O efeito no XS-1 ainda exige homologação.
- Alarmes locais com dias, estado e nome: envio explícito restrito ao primeiro slot experimental, até verificar a quantidade de slots e ACK no XS-1. Os nomes são locais. Hora automática é opt-in somente para endereço lembrado pelo usuário; não altera evidência de bind.
- Watchface Studio: editor local com recorte, zoom/pan, proporções, complicações simuladas, contraste, biblioteca e exportação PNG. Nada desse editor é transmitido por BLE. Resolução física ainda desconhecida.
- Analisador ordena tráfego por volume, mostra média e máximo de chunks, contagem de ACK ATT e somente marcadores textuais permitidos. Marcadores como DFU/OTA/WATCHFACE não provam destino do recurso; strings arbitrárias são ocultadas para proteger dados pessoais.
- CI compila debug e release sem distribuir, além de testes e lint.

Teste físico: autorize BLE, conecte e lembre o dispositivo já vinculado; ative segundo plano e confirme notificação, minimize e retorne; use desconexão manual e verifique cancelamento das tentativas. Teste hora opcional, FC, pulso e alarme primeiro slot; execute consulta 05 e depois o pipeline experimental, observe erros e mantenha captura HCI local. Compare histórico e séries instantâneas, teste exportações e filtro local de notificações, salve/duplique/exporte um mostrador. Siga o roteiro de captura oficial sem OTA.


## Checklist de homologação no aplicativo

Em Dispositivo > Avançado, abra o checklist. Cada relógio lembrado tem resultados independentes no SQLite (migração aditiva para versão 4). Registre OK, Falhou ou Pendente somente após observar o efeito físico; a observação técnica selecionada acompanha a exportação JSON/Markdown. Notas livres de até 120 caracteres permanecem exclusivamente no celular. Marcar OK não autoriza comandos, não altera confirmação de notificações nem avança offsets.

Complete primeiro conexão em segundo plano e reconexão, depois horário, levantar pulso, FC contínua, os quatro tipos de saúde v3, notificação de teste e alarme 1. Exporte o relatório antes de investigar uma captura de mostrador. Nenhuma transferência de recurso ou firmware é habilitada pelo checklist.
