# Privacidade na edição APK direta

A edição direta não declara nem oferece acesso às notificações de outros aplicativos, SMS ou serviços de acessibilidade. O serviço conectado BLE continua exibindo sua própria notificação através de POST_NOTIFICATIONS. O teste manual usa apenas texto sintético local e não lê notificações de terceiros.

O listener original permanece em `app/src/notificationIntegration/java/` (source set inativo, sem flavor configurado). Uma futura integração exige revisão de privacidade, aprovação da distribuição e nova autorização explícita; não se deve reativá-la na edição direta. O estado de homologação do teste sintético não é confirmação de encaminhamento real.

O CI inspeciona os manifests empacotados e os dos APKs Debug e Release. A publicação também verifica o APK assinado. As verificações não garantem aprovação pelo Play Protect; manter a proteção ativa e encaminhar eventuais bloqueios ao processo oficial de revisão.
