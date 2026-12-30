# Prisma 0.1.0-beta.15

Pré-release experimental do aplicativo Android para o X-Watch Prisma XS-1.

## Alterações

- Diagnóstico das consultas informativas IDO `02 02` e `02 07`, com indicação de tentativa em andamento, resposta recebida e timeout.
- Preservação em memória das evidências de timeout mesmo após a desconexão BLE, separadas do estado da conexão atual.
- Exportação compartilhável do diagnóstico de mostradores, incluindo respostas HEX disponíveis e informações de contexto BLE.
- Melhorias na limpeza de arquivos temporários e no compartilhamento de relatórios.
- Edição e exportação **local e experimental** de contêineres IWF.

## Limitações importantes

A transferência e instalação de mostradores IWF **não estão disponíveis**. O formato e o protocolo de instalação ainda não foram homologados no XS-1. Não há atualização de firmware, OTA nem gravação especulativa no relógio.

As consultas proprietárias IDO são experimentais. O ciclo completo de timeout, desconexão e reconexão ainda exige validação física com o relógio. O diagnóstico pode conter dados técnicos da sessão BLE; revise o conteúdo antes de compartilhá-lo.

## Instalação

Atualização do aplicativo Android pelo mecanismo de atualização existente, sujeita à continuidade do certificado de assinatura e à progressão do `versionCode`. Não desinstale a versão instalada para contornar falhas de assinatura.

O arquivo `SHA256SUMS.txt` acompanha o APK publicado para conferência de integridade.
