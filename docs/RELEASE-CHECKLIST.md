# Checklist de release (REL-03)

Passo a passo de cada publicação. Incorpora a regra do Andrey:
**antes de atualizar/publicar qualquer versão, conferir TODOS os
`.md` do projeto e coisas do tipo** e deixar tudo coerente com a
versão que vai sair. Andrey publica manualmente; a integração não
edita `.github/workflows/*` (403) — workflow novo/alterado só ele cola
na `main`. Sem pular número de versão; minor só com conteúdo
substancial (se estiver pouco, acumular na mesma versão).

## 1. Antes de fechar a versão

- [ ] Escopo fechado e testado no uso real (PC/OBS/celular quando a
      mudança tocar painel/overlay/remote).
- [ ] `cargo test` na raiz verde e `cargo clippy -- -D warnings`
      limpo; checks npm aplicáveis (`npm run check`,
      `npm run test:a11y-static`, `npm run test:net-budget` etc.).
- [ ] CI verde **do commit exato** que vai virar release (run nomeada;
      run antiga não serve de prova).
- [ ] Bump coerente em todos os lugares: `Cargo.toml`, `package.json`,
      versão exibida, `npm run test:appinfo`, VERSIONINFO/ícone.
- [ ] Cache do service worker bumpado em `src/web/sw.js`
      (`meetingpanel-shell-vX.Y.Z-N`, FE-05).
- [ ] Dependência nova (se houve): justificativa em
      `docs/DEPENDENCIES.md`, aviso em `THIRD-PARTY-NOTICES.md`,
      `cargo deny`/audit verdes.

## 2. Conferência de todos os .md (regra do Andrey)

- [ ] Percorrer o índice de `.md` do `AGENTS.md` um a um: README,
      CHANGELOG, ROADMAP, PENDING-FIXES, SECURITY, PRIVACY, DESIGN,
      PRODUCT, docs/*, texto da release e toda versão citada.
- [ ] Separar explicitamente: o que já está **publicado**, o que está
      só **no código** e qual é a **próxima** versão — nenhum doc
      citando versão/backend/recurso que já mudou.
- [ ] CHANGELOG: seção da versão nova completa, sem jargão de rodadas;
      "Não lançado" limpo ou movido.
- [ ] README: estado/versão, instruções de instalação e limites
      honestos (ex.: PWA só instala em contexto seguro; na LAN HTTP é
      página web pareada, sem service worker).
- [ ] `SECURITY.md`/`PRIVACY.md` coerentes com qualquer mudança de
      rede, pareamento, update ou dados guardados.

## 3. Artefatos (Windows + Linux juntos)

- [ ] `meetingpanel.exe` (Windows) e `meetingpanel` (Linux) do mesmo
      commit, baixados do CI verde.
- [ ] `SHA256SUMS` gerado (`scripts/checksums.sh`) e conferido contra
      os arquivos anexados — o self-update exige digest publicado e
      falha fechado sem ele.
- [ ] Opcionais quando forem: instalador NSIS, AppImage, `.deb`
      (mesma versão, gerados dos mesmos binários).
- [ ] APK Android `meetingpanel-android.apk` do mesmo CI verde anexado
      (o self-update do app busca esse asset; sem ele a release sai sem
      update p/ celular). Conferir versionCode monotônico e assinatura:
      sem os 4 secrets é debug-signed de teste — dizer isso no texto da
      release; com keystore definitiva, APK oficial assinado.
- [ ] Smoke test do exe baixado: abre, `/api/health` responde a
      versão nova, painel/overlay carregam, update de uma versão
      anterior funciona (ou registrar que só o teste do Andrey prova).

## 4. Publicar (Andrey)

- [ ] Tag `vX.Y.Z` (pre-release de teste: `vX.Y.Z-dev.N`, marcada
      como pre-release, binário nascido com essa versão no Cargo).
- [ ] Texto da release em **português e inglês separados por uma
      linha `---`**, sem jargão interno, dizendo o que mudou para o
      operador e limites conhecidos.
- [ ] Assets anexados: exe Windows + binário Linux + APK Android
      (+ SHA256SUMS e opcionais). Conferir na página da release depois de publicar.
- [ ] Canal Estável só recebe release estável; Teste/Alpha conforme
      `docs/DISTRIBUTION.md`.

## 5. Depois de publicar

- [ ] Atualizar README/ROADMAP/CHANGELOG para "publicada" com a run e
      a data; fechar pendências resolvidas em `docs/PENDING-FIXES.md`.
- [ ] Conferir self-update a partir da versão anterior (digest,
      health-check, rollback `.old.exe` limpo no boot seguinte).
- [ ] Registrar o que ficou para a próxima versão sem prometer data.
