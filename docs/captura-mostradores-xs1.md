# Captura de uma troca de mostrador no XS-1

Objetivo: observar uma operação legítima do VeryFit, sem tentar escrever firmware ou reproduzir pacotes desconhecidos. O botão de envio do XWatch continua desabilitado.

1. No Android, abra Opções do desenvolvedor e habilite Registro de rastreamento HCI Bluetooth (Bluetooth HCI snoop log), modo completo se disponível. Desligue e religue o Bluetooth para iniciar uma sessão nova.
2. Desconecte o XWatch. No VeryFit, conecte ao seu XS-1 já vinculado. Aguarde a sincronização inicial. Evite outras operações e aparelhos BLE.
3. Anote o horário local e use uma única imagem de teste sem informações pessoais. Anote resolução, formato e tamanho em bytes do arquivo original. Escolha a imagem na opção de mostrador personalizado, confirme o recorte e envie uma única vez. Aguarde até o relógio mostrar a imagem ou o aplicativo sinalizar erro. Anote horário e resultado.
4. Em seguida, nas Opções do desenvolvedor, gere um relatório de erros completo (ou use `adb bugreport xs1-wallpaper.zip` a partir de um computador autorizado). Procure no ZIP por `btsnoop_hci.log` ou arquivos equivalentes dentro de `FS/data/misc/bluetooth/logs/`. O caminho varia por fabricante. Alguns Androids produzem apenas registros filtrados; se o conteúdo ATT não estiver disponível, registre essa limitação.
5. Desative o registro HCI. Importe somente o arquivo btsnoop no XWatch em Dispositivo > Avançado > Analisar captura. Preserve o original localmente e não publique o relatório integral: pode conter endereços, informações de saúde e credenciais. Se for compartilhar, isole a sessão pertinente e remova dados pessoais.
6. Compare os handles mapeados por conexão, as escritas ATT e notificações dentro da janela anotada. Identifique UUID/canal real (inclusive 0AF1/0AF2, 0AF6/0AF7 e handles desconhecidos), tamanho total, cabeçalho/assinatura, resolução/formato efetivamente transmitido, ordem/tamanho de chunks e a resposta final. O formato do arquivo original pode diferir do transferido. Não inferir ACK apenas pelo sucesso ATT ou tratar o pacote como OTA.

## Configurações de dispositivo

Referência comportamental: d3nd3/gadgetbridge-veryfit, TooburSupport.java e TooburV3HrPackets.java. Implementação independente em Kotlin; nenhuma cópia de código AGPL. Na referência executável, o HR v3 usa TX 0AF6 e RX 0AF2, apesar de descrições que associam genericamente sync v3 a 0AF1. O pulso usa 03 28; o HR legado 03 25 não carrega intervalo. Não há fallback automático após timeout (risco de resposta tardia); a rota legada é escolhida apenas se a notificação bulk não estiver disponível.

Para validar: conecte normalmente, confirme o vínculo quando necessário, troque de abas enquanto aguarda uma consulta, habilite levantamento de pulso e observe a tela. Reconecte para uma nova tentativa do mesmo controle nesta versão. Configure FC contínua, aguarde o intervalo selecionado e observe no relógio. Colete `adb logcat -s XWatchIdoEntry` ou exporte o relatório pelo Avançado. TX/ATT e RX são evidências distintas; compare o efeito físico, pois a resposta v3 ainda não comprova aplicação da configuração no XS-1.
