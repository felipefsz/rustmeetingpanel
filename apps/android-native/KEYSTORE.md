# Assinatura do APK — passo do Andrey (uma vez)

O self-update só instala APK assinado com a **mesma chave** da instalação
atual. A chave é sua, fica **fora do repo**, com backup. Perder a chave =
todo mundo reinstala o app do zero (pareamento refeito). A chave definitiva é o seu passo. Exceção única: `test-signing.keystore.b64`
(chave de TESTE pública em base64, senha `android`) versionada só pra build de teste
atualizar por cima sem desinstalar — qualquer um assina com ela, nunca
usar como oficial. Sem secrets, ela alimenta o Alpha **de teste**
rotulado no app; com secrets, o Alpha oficial vence.

## 1. Decidir o `applicationId` antes de distribuir

Hoje: `com.aistudio.meetingpanel.mpctrl` (herdado do AI Studio, funciona no
seu celular). Trocar (ex.: algo seu e definitivo) exige **reinstalar uma
vez** e reparear; depois de distribuir, trocar quebra a atualização de
todos. Recomendação: decidir agora — o APK já circula como Alpha de teste;
trocar depois quebra a atualização de quem já instalou.
Se trocar, é uma linha em `app/build.gradle.kts` (`applicationId`) — peça
que eu faço junto com a primeira build assinada.

## 2. Gerar a chave (no seu PC, fora da pasta do projeto)

Precisa do JDK (vem com o Android Studio). Guarde a senha num gerenciador
de senhas; sem ela a chave não abre.

```powershell
keytool -genkeypair -v -keystore "$HOME\meetingpanel-upload.jks" `
  -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

- Backup: cópia do `.jks` em outro lugar seguro (pen drive/nuvem privada)
  + senha no gerenciador. **Nunca** commitar, anexar em issue ou mandar
  pra IA.
- Confira a impressão digital (pra registrar e conferir builds depois):

```powershell
keytool -list -v -keystore "$HOME\meetingpanel-upload.jks" -alias upload
```

## 3. Ligar a build local (opcional)

Copie `keystore.properties.example` para `keystore.properties` nesta pasta
(ignorado pelo Git) e preencha caminho/senhas. Sem isso (e sem os secrets
no CI), `assembleRelease` sai assinado com a **chave de teste estável**
`test-signing.keystore.b64` (mesma em todo CI/local): atualiza por cima sem
desinstalar, artifact `meetingpanel-android-debug-signed`, aceito pelo app como
Alpha **de teste** rotulado (não oficial). Na transição da chave antiga pra esta, desinstala uma
última vez. Com secrets, a chave definitiva vence automaticamente.

## 4. CI (GitHub Actions) — contrato que o app espera

O app (canais Estável/Teste/Alpha, igual ao desktop) lê:

| Canal | Onde | Asset/artefato |
|---|---|---|
| Estável | release `vX.Y.Z` | `meetingpanel-android.apk` |
| Teste | pre-release `vX.Y.Z-dev.N` | `meetingpanel-android.apk` |
| Alpha | run verde de `rust.yml` na main | artefato oficial `meetingpanel-android-latest`; sem secrets, `meetingpanel-android-debug-signed` como Alpha de teste rotulado (ZIP com o APK), via nightly.link |

Digest SHA-256 vem da API do GitHub (`digest` do asset/artefato); sem
digest ou divergente, o app recusa instalar (fail-closed).

Segredos do repositório (Settings → Secrets → Actions), criados por você:

- `ANDROID_KEYSTORE_BASE64` — o `.jks` em base64
  (`[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\meetingpanel-upload.jks"))`)
- `ANDROID_STORE_PASSWORD`, `ANDROID_KEY_PASSWORD`, `ANDROID_KEY_ALIAS` (`upload`)

O job Android já roda no CI (`rust.yml`, colado pelo Andrey; a
integração não edita workflows). Quando os secrets existem, ele
decodifica a chave num arquivo temporário do runner (sem secrets —
estado atual — assina com a chave de teste estável), exporta `KEYSTORE_PATH`, `STORE_PASSWORD`,
`KEY_PASSWORD`, `KEY_ALIAS` e carimba a identidade da build:

- `MP_VERSION_NAME` (ex.: `2.8.0` ou `2.8.0-dev.1`) e
  **`MP_BUILD_SEQ=${{ github.run_number }}` em TODOS os canais** — o
  `versionCode` vira `1_000_000 + seq`, monotônico por build (o Android
  recusa instalar versionCode menor; sem isso, trocar de canal quebra).
  `MP_VERSION_CODE` explícito também é aceito, mas precisa ser igualmente
  monotônico entre builds/canais — nunca derivar só do SemVer.
- **Sem oferta de downgrade**: o app só oferece versão estritamente mais
  nova (Alpha: run mais novo). Quem está em Teste/Alpha volta ao Estável
  na próxima estável maior que a instalada (ou reinstalando manualmente);
  o instalador ainda confere pacote/versionCode/assinatura do APK baixado
  antes do commit e recusa downgrade com mensagem clara.
- Alpha também: `MP_BUILD_RUN_ID=${{ github.run_id }}`,
  `MP_BUILD_SHA=${{ github.sha }}`, `MP_BUILD_SOURCE=alpha`
  (Teste: `dev`; Estável: `stable`)

Comando: `gradle :app:assembleRelease :app:testDebugUnitTest` em
`apps/android-native/` (JDK 17+ e Android SDK no runner). Tamanho
atual: ~3,5 MB (R8 + shrink ligados; teto do Andrey: 50 MB, o mais
leve possível sem remover biblioteca nativa que funciona).
**Atenção:** o repo não tem `gradle/wrapper/gradle-wrapper.jar` nem
`gradlew.bat` (só o script `gradlew` + `gradle-wrapper.properties`
apontando p/ Gradle 9.3.1), então `./gradlew` ainda não roda — o job
do CI usa `gradle/actions/setup-gradle` (Gradle 9.3.1). Conferido em
2027-01-02: a distribuição local do Gradle 9.3.1 **não** traz um
`gradle-wrapper.jar` pronto p/ copiar (só
`lib/gradle-wrapper-shared-9.3.1.jar` e
`lib/plugins/gradle-wrapper-main-9.3.1.jar`, que não são o jar do
wrapper), e o jar vindo de ZIP de terceiros não entra sem
verificação. Caminho certo: gerar com o próprio Gradle/Android
Studio (`gradle wrapper --gradle-version 9.3.1`, fora deste ambiente
— Gradle local aqui abriria porta fora do pool aprovado), conferir
o SHA-256 publicado do wrapper, commitar jar + `gradlew.bat` juntos
e aí `./gradlew` passa a valer local e no CI. O job Android vigente é o do
`rust.yml` no GitHub (6 jobs; CI run 229 é a do bloco 42 — só
baixar com verde conferido; APK debug-signed sem secrets).

## 5. Primeira instalação

APK assinado com a chave nova não atualiza por cima de build com outra
assinatura (ex.: a do AI Studio/debug): desinstale a antiga, instale a
nova, repareie uma vez. Daí em diante o self-update cuida. O mesmo vale
ao contrário: o APK debug assinado não atualiza por cima do oficial.
