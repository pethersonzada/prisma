# Primeira enumeração BLE do XS-1 físico

Data: 2026-12-28. Origem: relatório exportado do aplicativo Android 0.1.0-beta.3, fornecido pelo proprietário. O relógio estava desvinculado do VeryFit.

## Observações reproduzidas
- Nome anunciado: `XS-1`. Outros dispositivos próximos apareceram como `Sem nome`.
- Três conexões com o XS-1 completaram descoberta GATT com código de encerramento 0.
- Em cada conexão foram encontrados os mesmos quatro serviços:
  - `0x1801` Generic Attribute: `0x2A05` INDICATE, `0x2B29` READ/WRITE, `0x2B2A` READ.
  - `0x1800` Generic Access: `0x2A00`, `0x2A01`, `0x2A04`, todos READ.
  - `0x180F` Battery Service: `0x2A19` READ/NOTIFY.
  - `0x0AF0` serviço não classificado: `0x0AF6` READ/WRITE_NO_RESPONSE/WRITE, `0x0AF7` READ/NOTIFY, `0x0AF1` READ/WRITE_NO_RESPONSE/WRITE, `0x0AF2` READ/NOTIFY.
- Houve tentativas anteriores de conexão sem descoberta confirmada, incluindo um timeout de 20 segundos. Não associar essas tentativas ao XS-1 sem evidência do nome ou identificador.
- A enumeração apenas consultou metadados de serviços e propriedades. Não houve leitura de valores, escrita ou comando de atualização.

## Hipóteses, não fatos
- Os pares `0x0AF6/0x0AF7` e `0x0AF1/0x0AF2` podem representar canais de comando e resposta. Ainda não há evidência sobre payloads, autenticação, criptografia ou finalidade.
- A presença de características WRITE **não** confirma DFU, bootloader, SoC ou compatibilidade com outro firmware.
- O QR Code e a indicação VeryFit vistos no relógio podem servir ao vínculo com o aplicativo oficial. O conteúdo do QR não foi analisado e não deve ser publicado sem revisão de privacidade.

## Próxima etapa autorizável e não destrutiva
1. Ler apenas características padronizadas de baixo risco, como nome GAP `0x2A00`, aparência `0x2A01` e nível de bateria `0x2A19`, mediante ação explícita no app.
2. Inspecionar anúncios BLE e identificadores de fabricante **sem** exportar identificadores persistentes ou payloads brutos.
3. Estudar documentação pública e comportamento autorizado do VeryFit, sem enviar comandos desconhecidos a `0x0AF0`.
4. Preservar logs sem endereços MAC e registrar versão do aplicativo e contexto do teste.

## Limites
SoC, flash, protocolo de pareamento, DFU, bootloader e recuperação continuam desconhecidos. Nenhuma gravação, desbloqueio ou flash deve ocorrer sem recuperação comprovada e autorização específica.

## Comparação externa: Toobur/VeryFit

Uma [investigação pública de outro relógio Toobur](https://github.com/d3nd3/toobur-veryfit-research/blob/main/scripts/toobur_gatt_dump.py) lista o serviço `0x0AF0` e as características `0x0AF1`, `0x0AF2`, `0x0AF6` e `0x0AF7`. A coincidência torna uma relação com a família investigada uma hipótese útil, mas não identifica o chipset do XS-1 nem demonstra compatibilidade de pacotes, autenticação ou firmware. O código externo inclui operações ativas e de OTA; nenhuma delas foi executada ou incorporada aqui. A análise considerou somente a nomenclatura dos UUIDs públicos, sem copiar código externo.
