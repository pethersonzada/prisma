# Hipótese IDO/VeryFit para XWatch Prisma XS-1

Evidências observadas no XS-1: serviço GATT 0x0AF0, características 0x0AF1/0x0AF2/0x0AF6/0x0AF7, identificador de publicidade 0x1EB0, firmware exibido 1.01.04. Inscrição física informada: **XSWOPQI 010A**, significado desconhecido.

Fonte de referência: [Toobur A200 Protocol](https://github.com/d3nd3/toobur-veryfit-research/blob/main/A200-PROTOCOL.md). O repositório não declara licença de reutilização; nenhum código dele foi copiado. O Gadgetbridge VeryFit tem licença AGPL-3.0 e também não teve código incorporado.

A documentação A200 associa 0x0AF6 a envio de comandos curtos e 0x0AF7 a notificações; 0x0AF1/0x0AF2 são usados para tráfego volumoso. A consulta `02 01` solicita informações do dispositivo; o parser local exige resposta `02 01` com pelo menos oito bytes e interpreta identificador little-endian, código numérico de firmware, modo e estado/percentual de bateria.

**Limite de evidência:** esse formato foi documentado para o Toobur A200, não confirmado no XS-1. A presença de UUIDs coincidentes não prova chipset Realtek nem compatibilidade binária. O código atual prepara apenas o decodificador e testes, **não envia a consulta ao relógio**.

Próxima integração: ativação manual na interface, assinatura CCCD de notificações, serialização das operações GATT, timeout, limpeza ao desconectar e validação de resposta por sessão. Bloquear SET, BIND, OTA, reset, gravação de flash e comandos arbitrários até autorização específica e recuperação comprovada.
