# Pendências dos críticos (não ignorar)

Atualizado 2026-12-14 após varredura completa do port. Itens riscados
foram verificados no código/testes; o restante é o que falta de verdade.

## Engenharia
- [x] Timeline automática completa (regra do Andrey, relógio próprio)
- [x] ETag/304 state+vídeo; Host/Origin/CSRF; GUID CSPRNG (getrandom)
- [x] Upload em streaming .part com teto durante a leitura
- [x] Exclusão de mídia com contagem de referências
- [x] Calendário single-flight + teto de bytes (2 MiB)
- [x] catalog_refresh com worker real; sourceProfile filtrado
- [x] Download: cópia local no play, retry/backoff, progresso contínuo
- [x] state.rs morto removido
- [ ] Download: quota de disco e varredura de .part órfãos no boot
- [ ] SSE: teto de conexões por cliente
- [ ] Playlist: leitura em streaming (hoje buffer até o teto)

## Design
- [x] Indicador "no ar" persistente; confirmação de descarte/destrutivo
- [x] Prontidão por item; idade do cache; toast de download unificado
- [x] Mobile /remote com hierarquia própria; QR com papéis ver/operar
- [x] Switch único; Esc/X/backdrop com política única
- [ ] Selo único Celebração/assembleia/visita; status de fontes em uma linha
- [ ] Teste visual de regressão do kit Astryx

## LAN/pareamento
- [x] Middleware auth, papéis por rota, localhost-only, TTL operate 12h,
      rate-limit no claim, CSPRNG, LAN opt-in desligada por padrão
- [ ] HTTPS na LAN (hoje HTTP com aviso; PWA instalável depende disso)

## Rodada v2.5.0 (2026-12-15)

- [x] CSRF nas mutações localhost-only: exigem header
      `X-MeetingPanel-Action` ou Origin/Referer loopback (POST cross-site
      vindo do navegador do operador não passa mais só por ser loopback);
      POSTs de operação (timer/action/video/speaker/notification) seguem
      isentos como superfície Stream Deck documentada. Helpers de POST
      dos testes Node diretos mandam o header.
- [ ] Workflow (colagem manual do Andrey na main; a integração não edita
      `.github/workflows/rust.yml`): incluir `"build.rs"` nos `paths` de
      push e de pull_request — hoje mudar só o `build.rs` não dispara CI.
      `src/web/**` já está coberto por `"src/**"` (o job frontend local
      roda nesses pushes); na mesma colagem, vale incluir `"tests/**"` e
      `"package.json"` para o job frontend disparar quando só o teste ou
      o script de check mudar.
- [x] Assets estáticos sem compressão nem cache de navegador: abrir
      painel/remote/app pela LAN baixa ~1 MB de JS/CSS/HTML a cada vez
      (respostas `no-store`). Avaliar gzip/br pré-comprimido no build e
      ETag/Cache-Control nos assets versionados pelo binário.
- [x] `/api/calendar` sem cache negativo: falha/ausência no hub pode ser
      rebuscada a cada chamada (amplificação de requisições externas);
      guardar o resultado negativo por alguns minutos, como o positivo.
- [x] Papel "view" recebe o snapshot completo de `/api/state`/SSE
      (inclui settings e dados que a tela de só-ver não usa); avaliar
      projeção reduzida para esse papel, sem quebrar o remote.

- [x] SSE reautentica a cada ping/emissão: revogar aparelho ou expirar
      sessão encerra o stream; troca de papel reflete sem reconectar.
- [x] `/api/calendar` não serve mais `profileKey`/`fetchedOn` (guid).
- [x] Compressão no primeiro load: prewarm em background no boot,
      gzip nível 6 e 304 frio sem comprimir. View abrindo `/panel`
      direto é redirecionado (302) ao `/remote` com explicação.
- [ ] Dependências: `glib 0.18.5` (RUSTSEC-2024-0429) e
      `proc-macro-error 1.0.4` (RUSTSEC-2024-0370) só entram no lock via
      stack GTK de tray-icon/tao/wry (cfg Windows; GTK não compila no
      binário). Corrigir exige bump grande (tray-icon 0.21→0.28,
      tao 0.34→0.38, wry 0.54→0.58) com teste no Windows — decisão
      futura, fora da v2.5.0. Idem reqwest 0.13/rusqlite 0.44/
      tower-http 0.7 (fora do req atual). Confirmar com `cargo deny
      check` no CI no próximo push.
- [ ] Assembleia A/B sem grupo configurado no perfil: hub casa por
      prefixo e traz A e B; selo mostra a mais próxima. Operador deve
      setar o grupo; avaliar aviso na tela quando o grupo estiver vazio.
- [ ] Labels/detalhes do checklist ainda vêm PT do servidor (ids
      existem para mapear no front); `copyDiagnostics` ainda sem o
      fallback de clipboard do relatório.
