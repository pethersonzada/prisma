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

O relatório compartilhado substitui endereços MAC por um marcador. Ainda assim, revise nomes de dispositivos e quaisquer dados pessoais antes de publicar. Nenhum dado é enviado automaticamente para servidores.

## Limitações e segurança
- O app enumera apenas metadados GATT; **não lê valores de características, não escreve, não assina comandos, não inicia DFU, não grava flash**.
- A enumeração pode falhar se o relógio estiver conectado ao aplicativo oficial ou exigir emparelhamento.
- UUIDs sozinhos não provam chipset, fabricante do SoC ou compatibilidade com firmware alternativo.
- Não executar desbloqueio, dump de flash, gravação ou substituição de bootloader sem identificação documental do hardware, procedimento de recuperação comprovado e autorização específica.
- Não publicar firmware proprietário, chaves, identificadores pessoais ou dumps.

## Próxima etapa
Com o relatório do relógio real, classificar os serviços identificados, comparar apenas com documentação pública e definir uma investigação não destrutiva do protocolo de atualização. Separar fatos observados de hipóteses.
