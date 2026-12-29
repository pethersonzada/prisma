# Validação física de entrada (bind, QR e hora)

Escopo: relógio de propriedade do operador. Não é procedimento de recuperação de
firmware, quebra de autenticação, reset ou substituição de vínculo de terceiros.
A conexão GATT confirma apenas transporte. Não executar nenhum comando automaticamente.

## Evidências originais da referência

- [TooburSupport.java](https://github.com/d3nd3/gadgetbridge-veryfit/blob/master/app/src/main/java/nodomain/freeyourgadget/gadgetbridge/service/devices/toobur/TooburSupport.java):
  bind manual, 04 01 com cauda F1 ...; unbind 04 02 com mesma cauda
  explicitamente descrita pelo autor como hipótese simétrica.
- [reinstall_app_bind_full.txt](https://github.com/d3nd3/toobur-veryfit-research/blob/main/packetdumps/logcat/reinstall_app_bind_full.txt#L241-L267):
  TX 04 01 F1 01 01 02 02 01 00 (9 B); notificação 04 01 seguida
  de 18 bytes zero; evento 200 com erro zero e modo bind no log da biblioteca.
  Há 07 40 RX/TX intercalados, mas a função e os efeitos no XS-1 ainda são
  desconhecidos. A implementação apenas registra esse evento; se houver
  timeout, não tenta responder ou repetir automaticamente.
- A mesma captura não contém execução bem-sucedida de unbind 04 02.
  Portanto o botão é experimental, exige autorização explícita e só está
  disponível depois do ACK de bind nesta sessão. Pode causar perda de dados.
- [ID115Support.setTime](https://github.com/d3nd3/gadgetbridge-veryfit/blob/master/app/src/main/java/nodomain/freeyourgadget/gadgetbridge/service/devices/id115/ID115Support.java#L138):
  calendário local, ano LE, mês/dia, horas/minutos/segundos, semana
  de segunda=0 a domingo=6, 10 bytes no ID115 legado.
- [captura VeryFit](https://github.com/d3nd3/toobur-veryfit-research/blob/main/packetdumps/logcat/reinstall_app_bind_full.txt#L1066-L1095):
  03 01 EA 07 03 13 0C 07 2A 03 00 00 00 00 00 00, horário local
  19/03/2026 12:07:42, quinta-feira. ACK 03 01 mais 18 zeros.
  Usamos a variante de 16 bytes; não transmitimos o offset de fuso/DST
  separadamente, pois os seis bytes finais permanecem zero nas capturas.
  A hora é derivada do fuso atual do Android no instante do envio.

## Fluxo implementado

1. GATT 0AF0, WRITE 0AF6, NOTIFY 0AF7 (normal), 0AF2 opcional quando
   descoberto. CCCDs confirmados em série antes da escrita; nenhum envio
   paralelo com GET, RSSI ou leituras proprietárias.
2. Bind manual permitido uma vez por sessão. Enviar exatamente o frame
   de referência e aguardar **ACK ATT e RX da operação**, em qualquer ordem.
   Apenas o padrão de resposta de 20 bytes com cauda zero é reconhecido.
   Status diferente ou resposta curta vira evidência não homologada, jamais
   libera horário. É possível observar a saída do QR sem receber esse ACK;
   nesse caso registrar a divergência, não forçar sucesso.
3. Confirmação visual pelo usuário da saída do QR. Só depois liberar
   "Sincronizar horário". ACK ATT não significa que o relógio aceitou.
4. Enviar 03 01 no canal normal, aguardar os dois eventos e comparar a
   hora mostrada. O controle de repetição é limitado à sessão
   (GET/SET legado não tem identificador de transação).
5. Unbind opcional exclusivamente por confirmação manual. Não testar
   durante a primeira homologação de bind. Depois de ACK compatível,
   fechar GATT para exigir nova sessão. O ACK não comprova apagamento
   do vínculo; verificar fisicamente.
6. Timeout de 10 segundos fecha a sessão. Nenhuma repetição automática.
   Troca de GATT invalida toda evidência de vínculo, inclusive confirmação
   física e hora. Callbacks da conexão antiga são ignorados.

## Roteiro no Edge 60 Neo

1. Instalar o APK de teste (debug exige assinatura compatível; se a versão
   instalada tem assinatura diferente, não desinstalar para perder dados;
   usar um APK experimental assinado pela chave original quando autorizado).
2. Desativar conexão de outros apps com o relógio; não é preciso instalar VeryFit.
3. Nas opções de desenvolvedor, ativar o log HCI Bluetooth e, se necessário,
   reiniciar Bluetooth antes da sessão. Com ADB autorizado, iniciar:
   
   `adb logcat -v threadtime -s XWatchIdoEntry:I '*:S' > xwatch-entrada-logcat.txt`

4. Abrir XWatch > Buscar dispositivos > selecionar o relógio. Conferir
   serviço 0AF0 e canais. Consultar identificação antes do bind, se desejado.
5. Tocar "Vincular relógio (experimental)" e autorizar. Se houver prompt
   de confirmação legítimo na tela do dispositivo, seguir o prompt. Esperar
   TX 0AF6, confirmação ATT, RX 04 01 e registrar estado da tela:
   "QR permaneceu", "interface normal" ou "outro estado".
6. Somente se o relógio saiu do QR e o app mostrar ACK compatível, tocar
   "Confirmar saída do QR Code" e confirmar. Acionar "Sincronizar horário
   (experimental)" e comparar data, hora e minuto com o telefone.
7. Parar logcat (Ctrl+C). Se precisar analisar HCI, executar
   `adb bugreport xwatch-bugreport.zip` e procurar btsnoop_hci.log
   no ZIP; em alguns Android/OEMs a captura não é disponibilizada,
   pode estar filtrada ou usar caminho diferente. Importar somente a
   captura no analisador btsnoop, não o bugreport completo.
8. Compartilhar o relatório sanitizado do app e, se necessário, o logcat
   do tag dedicado. Não publicar o bugreport completo, QR bruto, endereço
   BLE, identificadores, dados de saúde ou credenciais. Revisar o HEX
   antes de compartilhar; conteúdos de firmware desconhecido podem conter
   dados pessoais. Desativar log HCI depois do teste.

Se a confirmação de bind não chegar ou o QR permanecer, parar nesse ponto.
Não disparar comandos adicionais como fallback, nem repetir bind várias vezes.
O próximo diagnóstico é a comparação do tráfego capturado, incluindo 07 40,
não a suposição de que a tela de QR é um erro de interface.

## Contrato de histórico v3 (documentação, sem transmissão nesta rodada)

Base: [LATEST_SYNC_PARSING.md §11](https://github.com/d3nd3/toobur-veryfit-research/blob/main/LATEST_SYNC_PARSING.md#11-gadgetbridge-toobur-what-runs-in-the-app-not-the-html-tools)
e [sync_example.txt](https://github.com/d3nd3/toobur-veryfit-research/blob/main/packetdumps/logcat/sync_example.txt).
O transporte de histórico usa 0AF1/0AF2, prefixo 33 por fragmento, magic
DA AD DA AD, comprimento LE e CRC, sequência LE16. O comprimento indica
o frame reagrupado sem 33. Validar o checksum antes de consumir ou salvar dados.

- 0x05: pedir tamanhos por tipo com registros tipo (u8) + offset (LE32).
  Na resposta o total agregado é LE32 no offset 11 do frame reagrupado;
  não prova ausência de mudanças em cada tipo.
- 0x04: ao confirmar tamanho, iniciar e encerrar individualmente por tipo.
  No frame TX bruto, operate em byte 12 (0=start, 1=stop), tipo em 13,
  indicador dia/contador em 14 e offset LE16 em 15–16.
- Tipos 01/02/03/08 são orientados a dias (SpO2, pressão/stress, HR,
  esporte); 04/06/07 são contadores (atividade, natação, sono).
  Em sync_example o esporte inicia no offset 78, o STOP volta a zero,
  mostrando por que não se deve presumir o mesmo offset em todas as fases.
- Persistir futuramente chave por aparelho, tipo e base de contagem,
  reconciliar LE32 vs LE16 sem truncar, conferir operação, tipo, sequência
  e CRC. Atualizar cursor apenas depois de persistência atômica de todos
  os itens e confirmação de encerramento. Em descontinuidade, interromper;
  não limpar histórico nem resetar offsets automaticamente.

Não há código que envie 0x05/0x04, leia histórico ou altere offsets nesta versão.
