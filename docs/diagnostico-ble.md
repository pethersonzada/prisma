# Diagnóstico BLE do X-Watch Prisma XS-1

## Objetivo
Levantar evidências sobre a interface Bluetooth Low Energy do relógio antes de qualquer investigação de bootloader ou firmware alternativo. A versão atual **não identifica o processador, o bootloader ou a possibilidade de recuperação**.

## Procedimento no Android
1. Ative Bluetooth no telefone e mantenha o relógio ligado, próximo e com bateria suficiente.
2. Abra **Diagnóstico BLE do relógio** no aplicativo XWatch XS-1.
3. Autorize as permissões solicitadas. Em Android 11 ou anterior, a descoberta BLE também pode depender da localização do telefone estar ativada.
4. Toque em **Buscar dispositivos (12 segundos)**. Selecione apenas um dispositivo que você tenha identificado como seu relógio. O nome anunciado pode variar.
5. Aguarde a conexão temporária e a enumeração dos serviços e características GATT.
6. Toque em **Compartilhar relatório** para enviar os metadados coletados. O aplicativo oculta endereços MAC Bluetooth no texto compartilhado.

## Dados coletados
- Nome BLE anunciado, endereço BLE e intensidade de sinal na tela local.
- UUID dos serviços e características GATT, e flags de propriedades.
- Estado e códigos de erro da descoberta.

O relatório compartilhado substitui endereços MAC e nomes de dispositivos por marcadores. Revise o relatório antes de publicar, pois outros identificadores podem aparecer. Nenhum dado é enviado automaticamente para servidores.

## Limitações e segurança
- A enumeração inicial apresenta metadados GATT. Com autorização no botão específico, o app lê nome, aparência e bateria quando disponíveis. **Não escreve, não inicia DFU e não grava flash**.
- A enumeração pode falhar se o relógio estiver conectado ao aplicativo oficial ou exigir emparelhamento.
- UUIDs sozinhos não provam chipset, fabricante do SoC ou compatibilidade com firmware alternativo.
- Não executar desbloqueio, dump de flash, gravação ou substituição de bootloader sem identificação documental do hardware, procedimento de recuperação comprovado e autorização específica.
- Não publicar firmware proprietário, chaves, identificadores pessoais ou dumps.

## Próxima etapa
Com o relatório do relógio real, classificar os serviços identificados, comparar apenas com documentação pública e definir uma investigação não destrutiva do protocolo de atualização. Separar fatos observados de hipóteses.

## Leituras padronizadas sob demanda

Após conectar ao XS-1 e descobrir os serviços, o botão **Ler nome, aparência e bateria** permite solicitar exclusivamente as características GATT padronizadas `0x2A00`, `0x2A01` e `0x2A19`, quando presentes e marcadas como READ. O aplicativo processa uma leitura por vez, com limite de 8 segundos por resposta, e encerra a conexão ao terminar. A enumeração inicial continua sem leitura de valores. Nenhum comando é enviado às características proprietárias `0x0AF0`. O relatório compartilhado oculta endereços BLE e o nome GAP; revise o conteúdo antes de divulgar.


## Recuperação de falhas GATT

Os callbacks de conexão, descoberta de serviços e leitura são encaminhados para a thread principal pela ponte GATT. O aplicativo descarta callbacks associados a conexões antigas. Uma falha de descoberta desabilita a leitura e encerra a conexão; a perda de permissão durante o encerramento também limpa o estado local. A reconexão permanece manual e depende de seleção anterior válida, sem repetição automática. O CI verifica transições da máquina de estados, mas a homologação de perda de sinal e revogação de permissões exige relógio e telefone reais.
