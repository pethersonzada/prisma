# Preparação da Prisma v0.1.0-beta.15

Esta é uma **candidata** de pré-release Android. Não representa autorização para publicar nem homologação de instalação IWF.

## Escopo

- Diagnóstico de consultas informativas IDO `02 02` e `02 07`, incluindo estados de tentativa, resposta e timeout.
- Preservação de evidências de timeout ao reiniciar a sessão BLE, com separação entre conexão atual e registro histórico em memória.
- Exportação compartilhável de diagnóstico IWF e melhorias no tratamento de arquivos temporários.
- Exportação local de contêiner IWF experimental, sem comprovação de compatibilidade com o relógio.

## Bloqueios e limites

- **Não** habilitar transferência IWF, OTA, firmware ou escrita especulativa no XS-1.
- Consultas e interpretação IDO permanecem experimentais, sem validação física integral do ciclo timeout/desconexão/reconexão.
- Nenhuma promessa de instalação de mostradores; o arquivo IWF exportado é somente um artefato local.
- Preservar `applicationId=br.com.xwatch.xs1`, assinatura original e restrições de permissões no APK Release.

## Critérios para liberar o acionamento manual

- [ ] CI do **commit exato** a publicar concluído com sucesso: testes Debug/Release, lint, compilação e auditoria de ambos os manifests.
- [ ] Conferir que o APK Release não contém `BIND_NOTIFICATION_LISTENER_SERVICE`.
- [ ] Confirmar versão inédita `0.1.0-beta.15` e usar **`versionCode=16` como candidato**: o workflow de publicação bem-sucedido da beta.14 registrou `VERSION_CODE: 15` e verificou progressão contra os APKs anteriores. O workflow da beta.15 deve conferir novamente **todos** os APKs publicados antes de criar a release.
- [ ] Confirmar que os segredos de assinatura e `PRISMA_RELEASE_TOKEN` estão disponíveis e que o token identifica `pethersonzada`.
- [ ] Confirmar SHA-256 do certificado do APK candidato contra APKs anteriores; preferir `PRISMA_ANDROID_CERT_SHA256` configurado com certificado confiável.
- [ ] Conferir as notas públicas e o bloqueio de transferência IWF.
- [ ] Somente então acionar manualmente `Publicar Android`, na `main`, canal `experimental`, com `confirmation=PUBLICAR`.
- [ ] Após publicar, verificar tag, indicação de pré-release, APK assinado, `SHA256SUMS.txt` e resultado do workflow.

## Notas propostas

Prisma 0.1.0-beta.15 aprimora a investigação BLE do X-Watch Prisma XS-1. As consultas informativas IDO agora distinguem tentativa em andamento, resposta recebida e timeout, e o relatório preserva evidências de falhas mesmo após desconexão. A exportação de diagnósticos IWF foi ampliada para facilitar a análise. A edição e exportação local de arquivos IWF continuam experimentais; **não há instalação de mostradores no relógio**. Não há gravação de firmware.

## Verificação física posterior

Testar com XS-1 real: conexão GATT, consultas 02 02 e 02 07, timeout, desconexão, reconexão, exportação de diagnóstico e ausência de escritas inesperadas. Registrar resultados sem publicar capturas sensíveis.

Para a migração de Secrets/Variables, consulte [o procedimento atualizado](credenciais-e-publicacao.md). Manter os valores e escopos originais; os nomes antigos permanecem fallback temporário.
