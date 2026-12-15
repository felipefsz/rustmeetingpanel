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
- [ ] Depois da publicação: compressão no primeiro load é síncrona
      (gzip best por asset, cacheado); avaliar pré-comprimir no build
      se o boot em PC fraco reclamar. View abrindo `/panel` direto
      recebe snapshot reduzido (superfície do view é o remote).
