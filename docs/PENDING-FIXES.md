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
