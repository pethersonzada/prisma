# Evidência física IDO da Prisma 0.1.0-beta.15

Fonte: relatório de diagnóstico de mostradores fornecido pelo testador, coletado em **2026-12-30T02:49:21.451Z**. Registro de uma sessão, sem reprodução independente.

## Contexto observado

- Estado de conexão informado: `READY`.
- Canais IDO informados: identificados.
- Identificador experimental de dispositivo: `0x1EB0`.
- Código de firmware informado: `1`.
- Ambas as consultas informaram **resposta recebida**.

## Respostas brutas

- Consulta `02 02` (20 bytes): `02 02 FB 0A FF 43 3F 6F 89 15 3F 0A 88 00 02 80 51 EF 64 02`.
- Consulta `02 07` (20 bytes): `02 07 00 04 40 FF 38 4C B5 3F 0B 19 00 E2 95 CF 57 01 00 14`.

O teste `IdoQueriesTest.respostasReaisDaBeta15PreservamPayloadSemInterpretacao` verifica comprimento, correspondência do comando, preservação exata do HEX, ausência de decodificação especulativa e rejeição de prefixos incompatíveis.

## Limites da evidência

As respostas comprovam recebimento e correspondência sintática nesta sessão; não comprovam o significado dos bits, suporte a IWF, handshake de transferência, perfil de destino ou método de recuperação. O código de firmware `1` e o ID `0x1EB0` continuam experimentais. A transferência IWF permanece bloqueada.

## Próxima coleta física

Repetir as consultas em pelo menos duas sessões independentes, incluindo desconexão e reconexão manual. Comparar HEX byte a byte, registrar divergências e observar timeout sem executar escrita de mostradores, OTA ou firmware.
