# Critérios para uma versão experimental publicável

Este documento é um checklist de liberação. CI aprovado não substitui testes no relógio físico.

## Evidências já disponíveis

- O teste físico da versão 0.1.0-beta.4 confirmou busca BLE, conexão, descoberta de serviços 0x1800, 0x1801, 0x180F e 0x0AF0, três leituras padronizadas e desconexão sem erro.
- O diagnóstico mais recente classifica serviços desconhecidos e mapeia propriedades GATT sem escrever no relógio.
- A aplicação não implementa autenticação proprietária, alteração de firmware ou recuperação de bootloader.

## Bloqueadores para publicar a próxima beta

- [ ] CI da versão candidata na main concluído com sucesso, incluindo testes e lint.
- [ ] Instalação e inicialização do APK candidato em Android compatível.
- [ ] Permissões Bluetooth concedidas e negadas sem falha ou travamento.
- [ ] Busca e conexão ao XS-1 real, descoberta GATT e desconexão.
- [ ] Leitura autorizada de nome, aparência e bateria sem escrita.
- [ ] Reconexão manual após desconectar, pelo menos três ciclos.
- [ ] Bluetooth desligado durante busca e conexão: aplicativo recupera estado sem travar.
- [ ] Relatório compartilhado e histórico não expõem endereços nem nomes sensíveis.
- [ ] Chave de assinatura da próxima beta é a mesma do APK confiável já instalado.
- [ ] XWATCH_SIGNING_CERT_SHA256 configurado e validado a partir do certificado confiável.
- [ ] versionCode maior que o da última release (beta.4: 4); tag inédita.
- [ ] Autorização explícita do responsável para disparar o workflow de publicação.

## Evidência mínima do teste físico

Registrar modelo e versão do Android, versão do APK, resultado de cada ciclo de conexão, lista de serviços e características, eventuais códigos de erro e confirmação de que nenhuma escrita GATT ocorreu. Compartilhar apenas relatórios sanitizados. Não incluir identificadores de dispositivos, tokens ou chaves.

## Limite da versão

A beta publicável é uma ferramenta de diagnóstico BLE. Não anunciar modificação de firmware, identificação do chipset, autenticação proprietária ou capacidade de recuperação até que sejam demonstradas. Qualquer gravação, desbloqueio ou apagamento requer autorização específica e procedimento de recuperação comprovado.
