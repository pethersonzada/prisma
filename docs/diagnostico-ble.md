# Diagnóstico BLE do X-Watch Prisma XS-1

## Objetivo
Levantar evidências sobre a interface Bluetooth Low Energy do relógio antes de qualquer investigação de bootloader ou firmware alternativo. A versão atual **não identifica o processador, o bootloader ou a possibilidade de recuperação**.

## Procedimento no Android
1. Ative Bluetooth no telefone e mantenha o relógio ligado, próximo e com bateria suficiente.
2. Abra **Diagnóstico BLE do relógio** no aplicativo XWatch XS-1.
3. Autorize as permissões solicitadas. Em Android 11 ou anterior, a descoberta BLE também pode depender da localização do telefone estar ativada.
4. Toque em **Buscar dispositivos (12 segundos)**. Selecione apenas um dispositivo que você tenha identificado como seu relógio. O nome anunciado pode variar.
5. Aguarde a conexão e a enumeração dos serviços e características GATT.
6. Toque em **Compartilhar relatório** para enviar os metadados coletados. O aplicativo oculta endereços MAC Bluetooth e nomes reconhecidos no texto compartilhado. Revise o relatório antes de enviá-lo.

## Dados coletados
- Nome BLE anunciado, endereço BLE e intensidade de sinal na tela local.
- UUID dos serviços e características GATT, e flags de propriedades.
- Estado e códigos de erro da descoberta.

O relatório compartilhado substitui endereços MAC e nomes de dispositivos por marcadores. Revise o relatório antes de publicar, pois outros identificadores podem aparecer. Nenhum dado é enviado automaticamente para servidores.

## Limitações e segurança
- A enumeração inicial apresenta metadados GATT. Com autorização no botão de dados básicos, o app lê características padronizadas disponíveis. O botão exploratório separado solicita leituras não padronizadas sob confirmação explícita. **Não escreve, não inicia DFU e não grava flash**.
- A enumeração pode falhar se o relógio estiver conectado ao aplicativo oficial ou exigir emparelhamento.
- UUIDs sozinhos não provam chipset, fabricante do SoC ou compatibilidade com firmware alternativo.
- Não executar desbloqueio, dump de flash, gravação ou substituição de bootloader sem identificação documental do hardware, procedimento de recuperação comprovado e autorização específica.
- Não publicar firmware proprietário, chaves, identificadores pessoais ou dumps.

## Próxima etapa
Com o relatório do relógio real, classificar os serviços identificados, comparar apenas com documentação pública e definir uma investigação não destrutiva do protocolo de atualização. Separar fatos observados de hipóteses.

## Leituras padronizadas sob demanda

Após conectar ao XS-1 e descobrir os serviços, o botão **Ler dados básicos** permite solicitar exclusivamente as características GATT padronizadas `0x2A00`, `0x2A01` e `0x2A19`, além de fabricante, modelo, revisão de hardware e revisão de firmware do serviço `0x180A` quando presentes e marcadas como READ. O aplicativo processa uma leitura por vez, com limite de 8 segundos por resposta, e mantém a sessão ao terminar. A enumeração inicial continua sem leitura de valores. Essa ação não acessa características do serviço desconhecido `0x0AF0`. O relatório compartilhado oculta endereços BLE e o nome GAP; revise o conteúdo antes de divulgar.


## Leituras exploratórias sob demanda

O botão **Investigar leituras proprietárias** é separado da leitura padronizada. Após confirmação, pode ler até oito características com READ de serviços não classificados, incluindo as do serviço 0x0AF0 quando presentes. Não realiza escrita, inscrição em notificações ou DFU. Respostas exploratórias podem conter bytes de significado desconhecido; revise cuidadosamente o relatório antes de compartilhá-lo e não publique conteúdo sensível. O QR Code é exibido localmente; o compartilhamento envia apenas um resumo sem o conteúdo opaco.

## Recuperação de falhas GATT

Os callbacks de conexão, descoberta de serviços e leitura são encaminhados para a thread principal pela ponte GATT. O aplicativo descarta callbacks associados a conexões antigas. Uma falha de descoberta desabilita a leitura e encerra a conexão; a perda de permissão durante o encerramento também limpa o estado local. A reconexão permanece manual e depende de seleção anterior válida e Bluetooth ligado, sem repetição automática. Ao desligar e religar o Bluetooth, a seleção é mantida enquanto a tela permanece aberta. A rotação normal mantém a instância da tela, a conexão GATT e os eventos não salvos; sair da tela ou encerrar o processo não oferece essa garantia. O alerta de perda de conexão só se aplica a uma sessão que chegou a confirmar os serviços. O CI verifica transições da máquina de estados, mas a homologação de perda de sinal e revogação de permissões exige relógio e telefone reais.
