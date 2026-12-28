# Histórico de diagnósticos BLE

O botão Salvar sessão guarda no armazenamento privado do app os eventos da tela após sanitização de nomes de dispositivos e endereços Bluetooth. O histórico mantém as 20 sessões mais recentes, com até 200.000 caracteres por sessão. O botão de histórico permite consultar ou apagar todas as sessões após confirmação e compartilhá-las como texto ou JSON. O JSON contém a data em milissegundos, versão do app que salvou a sessão e texto sanitizado.

A comparação usa apenas linhas de serviços efetivamente observados, sem inferir chipset ou protocolo. Serviços diferentes entre sessões podem resultar de descoberta incompleta ou de sessões com mais de uma conexão; não comprovam mudança no relógio. Compare sessões separadas e completas obtidas no mesmo dispositivo.

A sanitização não é uma garantia de anonimização de conteúdo arbitrário. Revise o relatório antes de compartilhá-lo. Não inclua valores proprietários, QR codes, credenciais ou capturas brutas. O histórico não substitui teste físico nem prova pareamento ou autenticação.


## Gestão individual e importação segura

O histórico permite excluir uma sessão isolada mediante confirmação, sem apagar as demais. A lista identifica a versão do aplicativo e a quantidade de sessões armazenadas.

A importação JSON de esquema 1 preserva o instante e a versão declarados no arquivo, desde que o instante seja positivo e não ultrapasse 24 horas no futuro, a versão tenha no máximo 64 caracteres e o relatório tenha até 200 mil caracteres. Arquivos repetidos são recusados. Os textos são sanitizados novamente antes de armazenar, inclusive na leitura de sessões antigas. O limite de retenção configurado continua valendo.

Os dados importados são observações externas: não comprovam a identidade do relógio, compatibilidade de firmware ou autenticação BLE.

## Ordem e retenção

As sessões são apresentadas pela data original, da mais recente para a mais antiga. Ao importar um diagnóstico antigo com o histórico cheio, a retenção mantém as sessões de data mais recente; uma importação antiga demais é recusada e não altera as sessões salvas. Isso evita que arquivos antigos substituam sessões recentes apenas por terem sido importados agora.

Ao aumentar o limite de retenção, o aplicativo considera as sessões ainda presentes no armazenamento local, inclusive aquelas que estavam ocultas pelo limite anterior. Sessões já excluídas definitivamente não são recuperadas.
