# Histórico de diagnósticos BLE

O botão Salvar sessão guarda no armazenamento privado do app os eventos da tela após sanitização de nomes de dispositivos e endereços Bluetooth. O histórico mantém as 20 sessões mais recentes, com até 200.000 caracteres por sessão. O botão de histórico permite consultar ou apagar todas as sessões após confirmação e compartilhá-las como texto ou JSON. O JSON contém a data em milissegundos, versão do app que salvou a sessão e texto sanitizado.

A comparação usa apenas linhas de serviços efetivamente observados, sem inferir chipset ou protocolo. Serviços diferentes entre sessões podem resultar de descoberta incompleta ou de sessões com mais de uma conexão; não comprovam mudança no relógio. Compare sessões separadas e completas obtidas no mesmo dispositivo.

A sanitização não é uma garantia de anonimização de conteúdo arbitrário. Revise o relatório antes de compartilhá-lo. Não inclua valores proprietários, QR codes, credenciais ou capturas brutas. O histórico não substitui teste físico nem prova pareamento ou autenticação.
