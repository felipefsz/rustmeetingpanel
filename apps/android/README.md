# Meeting Panel — APK Android (scaffold Tauri, guardado/pausado)

> **Estado (2026-12-16):** este scaffold Tauri está **guardado e pausado**.
> O app que **funcionou** no celular do Andrey (2026-12-14) é o nativo
> Kotlin/Compose + WebView em `apps/android-native/` — também pausado,
> foco é o painel. O texto abaixo é o registro do scaffold, não o caminho
> atual do app.

Casca **Tauri 2** fina sobre o controle remoto que já existe (`/remote` +
`/pair`, servidos pelo exe no PC). O app **não** embute o servidor nem o
frontend do painel: ele abre uma tela de conexão, valida o endereço do PC na
rede local e navega a webview para a origem do servidor
(`http://<ip-lan>:9387/remote`). Assim URLs relativas, cookie de sessão
pareada e SSE funcionam exatamente como no navegador, sem CORS e sem mudar a
API. Nada aqui entra no build atual: pasta separada, fora do crate Rust da raiz e do CI.

> Estado: scaffold não compilado (sem Android SDK neste ambiente). O primeiro
> build é o passo de validação, feito com o Andrey no Android Studio.

## Pré-requisitos (PC de desenvolvimento)

1. **Android Studio** (Ladybug ou mais novo) com, no SDK Manager:
   Android SDK Platform 34+, Build-Tools, **NDK (Side by side)** e
   Command-line Tools. Aceitar as licenças (`sdkmanager --licenses`).
2. **JDK 17** (o embutido no Android Studio serve).
3. **Rust** estável + alvos Android:
   `rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android`
4. **Tauri CLI 2**: `cargo install tauri-cli --version "^2" --locked`
   (ou `npm i -D @tauri-apps/cli@^2`).
5. Variáveis: `ANDROID_HOME`, `NDK_HOME` (pasta do NDK instalado) e
   `JAVA_HOME` apontando para o JDK 17.

## Primeiro build

```sh
cd apps/android
cargo tauri android init        # gera src-tauri/gen/android (não versionar à mão)
cargo tauri android dev         # emulador ou celular com depuração USB
cargo tauri android build --apk # APK de release (assinatura abaixo)
```

Depois do `init`, abrir `src-tauri/gen/android` no Android Studio para
depurar/assinar pela IDE se preferir. O projeto gerado é descartável:
regenerar com `init` em vez de editar à mão, exceto os dois ajustes abaixo,
que precisam ser reaplicados após regenerar (ou migrados para um plugin/
config quando o app sair do scaffold):

1. **Cleartext na LAN** — o servidor do PC é `http://` na rede local; sem
   isso o Android bloqueia a navegação. Aplicar
   `android-overrides/network_security_config.xml` (ver snippet do
   manifest). **Limite real:** o Android não restringe cleartext por faixa
   de IP (`<domain-config>` só casa host/IP literal exato, sem CIDR, e o IP
   do PC é dinâmico); no nível do SO o HTTP fica liberado em geral. Quem
   restringe é o app: tela de conexão só aceita IP privado:9387 e o guard
   de navegação no Rust (`navigation_allowed`) bloqueia redirect/deep link
   para domínio, IP público ou outra porta.
2. **Permissão de rede** — o template já traz `INTERNET`; conferir.

## Assinatura e distribuição

- Gerar keystore **fora do repo** (`keytool -genkeypair -v -keystore
  meetingpanel.keystore -alias meetingpanel -keyalg RSA -keysize 2048
  -validity 10000`) e guardar senha/backup com o Andrey: perder a chave =
  usuários precisam desinstalar para atualizar.
- Configurar `gen/android/keystore.properties` (não versionar) conforme a
  doc do Tauri 2 (signing Android). Distribuição inicial: APK direto
  (GitHub Release), sem loja — instalar exige permitir "fontes
  desconhecidas" no celular.

## Fluxo no celular

1. No PC: ligar a rede local na tela do app, reiniciar o programa, gerar o
   QR de pareamento (papel só ver/operar).
2. No app: colar o link do QR ou digitar o IP do PC. A tela de conexão
   (`dist/index.html`) só aceita IP privado/loopback na porta do servidor e
   navega para `/pair?token=…` (com código) ou `/remote` (já pareado —
   cookie da webview persiste entre aberturas).
3. Sessões: `operate` expira em 12 h, `view` em 30 dias (regra do servidor);
   expirou, gerar novo QR no PC.

## Já no scaffold

- **Leitor de QR nativo**: plugin oficial `tauri-plugin-barcode-scanner`
  (só Android/iOS, via invoke interno — `withGlobalTauri=false`, IPC só
  na tela local; página do PC não recebe comandos nativos); botão aparece
  só no APK, colar link continua como fallback.
- **Deep link** `meetingpanel://pair?host=<ip>&token=...` e
  `meetingpanel://remote?host=<ip>` (plugin oficial `deep-link`, scheme no
  `tauri.conf.json`; cold start + app aberto tratados na tela de conexão).
- **Tela de conexão Astryx mobile**: tokens do ui-kit (espaçamento 6,
  raio 8/12, alvo ≥48px, hairline, dark/light, reduced-motion), splash,
  passos 1-2-3, PCs salvos com sonda de alcance e esquecer, erro de
  offline/reconexão com causa + ação.
- **Ícone**: fonte `app-icon.svg` (logo B: painel com as faixas das seções). Nenhum
  PNG/ICO/ICNS existe no repo, por isso `tauri.conf.json` **não** aponta
  `bundle.icon` para arquivos inexistentes: gerar com
  `cargo tauri icon app-icon.svg` após o `init` (precisa PNG 1024 —
  exportar do SVG) e só então referenciar os arquivos gerados. Splash
  Android: `windowBackground #171512`.
- **Overrides Android** em `android-overrides/` (network security config +
  snippet do manifest) para reaplicar após regenerar o `gen/`.
- Briefing completo p/ outra IA continuar: `HANDOFF-GOOGLE-AI.md`.

## Próximos passos

- Primeiro build no Android Studio e teste em aparelho real.
- Avaliar HTTPS local na LAN (hoje HTTP com sessão pareada + papéis/TTL).
- iOS: só com Mac/Xcode disponível (fora de escopo por ora).
