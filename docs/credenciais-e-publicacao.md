# Credenciais, assinatura e publicação

Android nativo; GitHub Releases públicas, preservar identidade de assinatura e progressão de versionCode; não gravar firmware sem autorização específica.

## Padrão de nomes

Use `PRISMA_<FINALIDADE>` em GitHub Actions, maiúsculas e sublinhados. Segredos de autenticação, keystore privado, senhas e chaves privadas ficam em Secrets. Certificados públicos SHA-256 e configurações não sensíveis ficam em Variables quando o contrato do workflow permitir. O nome da variável interna de processo (por exemplo, EXPO_PUBLIC_API_URL ou KEYSTORE_B64) não é renomeado por conveniência.

## Migração aditiva

| Referência legada | Referência canônica |
| --- | --- |
| `secrets.ANDROID_KEYSTORE_BASE64` | `secrets.PRISMA_ANDROID_KEYSTORE_BASE64` |
| `secrets.ANDROID_KEYSTORE_PASSWORD` | `secrets.PRISMA_ANDROID_KEYSTORE_PASSWORD` |
| `secrets.ANDROID_KEY_ALIAS` | `secrets.PRISMA_ANDROID_KEY_ALIAS` |
| `secrets.ANDROID_KEY_PASSWORD` | `secrets.PRISMA_ANDROID_KEY_PASSWORD` |
| `secrets.XWATCH_RELEASE_TOKEN` | `secrets.PRISMA_RELEASE_TOKEN` |
| `secrets.XWATCH_SIGNING_CERT_SHA256` | `vars.PRISMA_ANDROID_CERT_SHA256` |

Durante a transição, o workflow seleciona a referência canônica não vazia e usa a legada como fallback. Cadastre os novos nomes no mesmo escopo da origem (repositório ou environment protegido); não mova secrets para um escopo mais amplo. Não remova nem revogue o nome antigo enquanto não houver backup testado e validação do fluxo novo. Nenhuma mudança no material criptográfico é necessária para renomear.

Nome do certificado público no cofre: `PRISMA_ANDROID_CERT_SHA256`. Conservar o pin e as verificações preexistentes.

## Backup e recuperação

Cofre local do proprietário: `Documents/Assinaturas/Prisma/prisma/`. Preservar o keystore original e seu alias, senha, certificado público, checksum e metadados de origem/escopo. Cifrar credenciais com o certificado de recuperação do proprietário; guardar a chave privada de recuperação e a senha separadamente. Não versionar ou imprimir valores; não executar exportação genérica de secrets; obter credenciais no provedor original ou cadastrar substitutas com menor privilégio quando não houver valor recuperável. Verificar a decifragem em ambiente independente antes de aposentar a credencial anterior. GitHub não disponibiliza valor plaintext das Actions secrets por API. Um inventário de nomes não é um backup dos valores.

## Publicação

Seguir o README, workflows ativos e gates do repositório. Não criar workflow de publicação alternativo sem justificativa, não usar artefato debug ou chave descartável como release, não contornar CI, pin, checksum, versionCode, aprovação ou restrição de canal. Registrar SHA aprovado, versão, código, certificado público, artefato, checks e destino. Nenhum token no histórico, no changelog, em issues ou logs.
