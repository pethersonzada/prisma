# Investigação de firmware e bootloader do X-Watch Prisma XS-1

## Estado das evidências
| Questão | Estado | Evidência exigida |
| --- | --- | --- |
| Identidade exata do SoC | Desconhecida | Marcação física, documentação do fabricante ou identificador técnico verificável |
| Família de MCU e arquitetura | Desconhecida | Datasheet e identificação inequívoca |
| Tipo e capacidade de flash | Desconhecidos | Datasheet, esquemático ou inspeção não destrutiva documentada |
| Bootloader atual | Desconhecido | Documentação pública ou observação segura do processo de inicialização |
| Protocolo de atualização | Não verificado | Tráfego autorizado e documentação, sem disparar DFU |
| Caminho de recuperação | Não comprovado | Procedimento reproduzível, equipamentos e validação |
| Serviços BLE do XS-1 real | Enumerados no relato do proprietário | [Relatório e limites das observações](evidencias-xs1-ble-real.md) |

## Fases e critérios de avanço

### Fase 1: inventário BLE
- Executar o diagnóstico Android no relógio próprio.
- Registrar versão do app, nome anunciado, UUIDs e propriedades GATT.
- Ocultar endereços e outros identificadores pessoais antes de compartilhar.
- Comparar serviços padronizados com as especificações Bluetooth SIG; registrar UUIDs desconhecidos como **não classificados**.

**Saída:** relatório com observações verificáveis. A enumeração de UUIDs não identifica, por si só, um SoC ou bootloader.

### Fase 2: investigação do aplicativo oficial
- Registrar nome, versão, origem e permissões do app oficial utilizado.
- Inspecionar apenas interações autorizadas e documentação pública.
- Distinguir anúncios BLE, conexão, leitura, escrita e possíveis serviços de atualização.
- Não enviar comandos de DFU, entrar em modo de atualização, extrair segredos ou redistribuir binários proprietários.

**Saída:** hipóteses sobre protocolo, cada uma com evidência e grau de confiança.

### Fase 3: identificação de hardware
- Priorizar manuais, certificações, documentação pública e fotografias legítimas já disponíveis.
- Se necessário, planejar inspeção física apenas após avaliação do risco de dano.
- Não presumir compatibilidade por aparência, nome comercial ou UUID genérico.

**Saída:** SoC e flash identificados com fontes independentes.

### Fase 4: viabilidade de recuperação
- Identificar interfaces documentadas de depuração/recuperação e eventuais proteções.
- Demonstrar procedimento de recuperação reproduzível **antes** de considerar qualquer gravação.
- Documentar riscos, pré-requisitos e autorização explícita separada.

**Bloqueio:** sem recuperação comprovada e autorização específica, nenhuma operação de escrita, desbloqueio, apagamento ou substituição de bootloader.

### Fase 5: arquitetura de firmware alternativo
Somente após concluir as fases anteriores: escolher toolchain, mapa de memória, estratégia de inicialização, drivers, testes e licenciamento. Manter firmware e app Android em módulos independentes.

## Registro de hipóteses
Cada hipótese deve conter: observação original, fonte, interpretação, alternativas plausíveis, confiança e experimento não destrutivo que poderia refutá-la. Não transformar hipótese em fato sem evidência.
