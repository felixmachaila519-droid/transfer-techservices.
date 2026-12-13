# Transfer TechServices — APK

App Android que faz as transferências de megas por USSD (`*162#`) quando o painel manda, e avisa o bot do resultado. Substitui os macros ENVIO AUTOMÁTICO do MacroDroid.

**O endereço do servidor não é fixo**: a app não traz nenhum endereço escrito. Em qualquer servidor onde o bot e o painel estejam, o painel gera um **código de ligação** (endereço + token) e colas na app. Se trocares de hospedagem, é só colar o código novo.

## 1. Gerar o APK (GitHub, sem Android Studio)
1. Cria um repositório no GitHub e carrega **todo o conteúdo desta pasta** (incluindo a pasta escondida `.github`). No computador, arrasta os ficheiros. No telemóvel, usa o Termux:
   ```
   termux-setup-storage
   pkg install git unzip -y
   cd ~ && unzip ~/storage/downloads/TransferTechServices.zip && cd TransferTechServices
   git init -b main && git add . && git commit -m "APK"
   git remote add origin https://github.com/SEU_USUARIO/transfer-techservices.git
   git push -u origin main
   ```
   (palavra-passe = *Personal Access Token* com permissões `repo` e `workflow`)
2. Separador **Actions** → espera o ✅ (3 a 6 min) → descarrega o artefacto `TransferTechServices-apk` (zip com o `app-debug.apk`).
3. Se der ❌, abre o passo "Compilar" e envia-me as últimas linhas do erro.

## 2. Instalar no telemóvel do bot
1. Instala o `app-debug.apk` (permite instalar de fontes desconhecidas; se o Play Protect avisar, "Instalar mesmo assim").
2. **Android 13 ou superior:** Definições → Apps → Transfer TechServices → ⋮ → **Permitir definições restritas** (senão o Android bloqueia a acessibilidade).

## 3. Configurar
1. No painel, aba **📲 Transfer**: confirma o endereço do servidor e carrega em **Copiar código**.
2. Na app: **📋 Colar código de ligação**, depois **🔌 Testar ligação** (deve dar ✅).
3. **🔐 Pedir permissões** (telefone e notificações).
4. **♿ Ativar acessibilidade**: abre a lista, escolhe **Transfer TechServices** e liga.
5. **🔋 Ignorar otimização de bateria**.
6. **▶️ Iniciar serviço**.
7. No painel, aba Transfer, em "Que SIMs usam o APK" carrega em **Usar o APK** em cada SIM. O bot passa a mandar as transferências para a app. O link antigo do MacroDroid fica guardado e podes restaurá-lo.
8. Faz um **teste** pequeno (aba Transfer → Teste) antes de usar a sério.

## Como a app faz a transferência
Chama `*162#` no chip certo (SIM1 = chip 0, SIM2 = chip 1) e segue os passos, que podes mudar na app:

| Texto no ecrã | Resposta |
|---|---|
| servicos | 8 |
| transferir | 2 |
| saldo | {quantidade} |
| numero | {numero} |

No fim procura as palavras de sucesso (`sucesso`, `permitida`). Se vir uma palavra de falha (`insuficiente`, `invalido`, `erro`, `nao permitida`…) ou o menu não responder em 25 s, devolve erro. O texto é comparado sem acentos e sem maiúsculas.

## Cuidados
- Use um telemóvel dedicado, ligado ao carregador, **sem bloqueio de ecrã** (o Android não deixa ler o menu USSD com o ecrã bloqueado).
- A app faz **uma transferência de cada vez**: o USSD só permite uma sessão por telemóvel.
- Se o menu da operadora mudar, ajusta os passos na app.
- Se o telemóvel mostrar o menu USSD noutra app (por exemplo `com.android.phone`), confirma no campo "Apps do diálogo USSD" o nome certo.
