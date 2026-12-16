# Crítica de design do painel (Impeccable/Astryx, adaptado)

Referências no repo: DESIGN.md, docs/UI-KIT.md, docs/ASTRYX-ADOPTION.md.
Paleta atual é aprovada pelo Andrey; não trocar cores sem pedido.

## Checklist rápido
- 60-30-10: neutros dominam, cor do mês apoia, acento semântico ≤10%.
- Tokens: espaçamento 6px, raios editorial/inner/element/container,
  concêntrico em superfície aninhada, hairline translúcida, OKLCH nas camadas.
- Estados: hover < destacado/foco < selecionado, visíveis nos dois temas;
  foco de teclado sempre visível; alvo de toque ≥44px (34px só no X de busca).
- Teclado: setas/Home/End/Esc/Tab, retorno de foco, um popover por vez.
- Movimento: molas Astryx, nada animando reprodução/polling; reduced-motion.
- Anti-slop: sem gradiente decorativo, sem sombra genérica, sem ícone fora do
  peso do texto (1.8px/16px), sem texto cortado com reticências evitável.
- Jakob: padrão familiar ganha (engrenagem, sino, Esc fecha).
- dvh no painel do operador; vh no overlay (canvas OBS fixo).

## Verificação
- Testes: `node tests/ui-kit-static.cjs`, suíte Playwright do repo.
- Visual: auditoria no Chrome do Andrey quando ele der acesso; declarar o que
  não foi visto (ex.: largura de celular, OBS real).
