# Referências externas avaliadas (2026-12-14)

Critérios: segurança é eliminatório; custo de tokens/complexidade conta; e nada
aqui vira dependência do app entregue — o usuário final não depende de rede além
das fontes oficiais de mídia. Estado do app: Rust oficial na `main`
(pública 2.7.0, código 2.8.0 em desenvolvimento); PowerShell é legado em
`legacy/ps1/`. Tudo abaixo é ferramenta de desenvolvimento ou
fonte de ideias. Nada virou dependência do app; skills de desenvolvimento podem existir
no ambiente do agente (ex.: `skills-lock.json`), fora do entregue.

## Vereditos

| Referência | O que é | Veredito |
|---|---|---|
| Impeccable (`pbakaus/impeccable`, Apache-2.0) | Vocabulário/comandos de design para agentes + detector determinístico de "AI slop" | **Referência principal de design.** `.impeccable/` é ignorado pelo git (local). Atenção: instalador via npx, hook a cada edição de UI e binário engine baixado; mitigar com commit fixado e sem atualização automática |
| Ponytail (`DietrichGebert/ponytail`, MIT) | Skill "sênior preguiçoso": reusar antes de escrever, código mínimo | **Adaptar ideias.** Incorporar a escada de decisão às instruções do projeto, sem plugin/hooks (há cópias falsas com executáveis; só fonte oficial) |
| Hallmark (`nutlope/hallmark`, MIT) | Skill de design anti-AI-slop | **Adaptar checklist.** Sobrepõe Impeccable/taste-skill; três skills de design geram instruções conflitantes |
| taste-skill (`leonxlnx/taste-skill`, MIT) | Direção de arte para agentes | **Adaptar ideias, sem instalar** (traz `install.sh`). Referência visual + checagem no navegador já é nosso fluxo |
| agent-skills (`addyosmani/agent-skills`, MIT) | 26 skills de engenharia por fase do ciclo | **Adaptar seletivamente:** security-and-hardening, code-review-and-quality, deprecation-and-migration, accessibility-engineering, code-simplification. Não instalar a coleção |
| find-skills / skills.sh (`vercel-labs/skills`, MIT) | CLI e diretório para descobrir/instalar skills | **Processo com trava:** descobrir sim; instalar só após ler SKILL.md e scripts, com commit fixado. Nunca `npx skills add` no automático |
| claude-code-setup (oficial Anthropic, Apache-2.0) | Varredura read-only que recomenda automações | **Adaptar ideias.** Útil se usar Claude Code no repo; redundante no fluxo atual |
| Caveman (`JuliusBrussee/caveman`, Apache-2.0) | Respostas telegráficas para economizar tokens | **Só a disciplina, não a voz nem a CLI** (telemetria ligada por padrão, compressão envia arquivos a provedor). Clareza em português vale mais que os ~3% extras |
| Graphify (`Graphify-Labs/graphify`, Apache-2.0) | Grafo de conhecimento do repo | **Ignorar por ora.** Repo conhecido e documentado; custo de gerar/manter supera o ganho. Reavaliar se a migração Rust crescer muito |
| yt-dlp (Unlicense) | Baixador genérico de vídeo | **Ignorar.** Mídia oficial vem da API pub-media, caminho correto e estável; embutir criaria superfície de atualização e termos de uso |
| Headroom (`headroomlabs-ai/headroom`, Apache-2.0) | Compressão de contexto via proxy/MCP | **Ignorar.** Proxy interceptando tráfego do agente é ponto sensível; nosso ambiente já compacta contexto |
| Superpowers (`obra/superpowers`, MIT, ~338k★) | Framework de skills/metodologia SDLC p/ agentes | **Adaptar ideias.** Brainstorming/TDD/subagentes já são nosso fluxo; instalar o pacote traria cerimônia e hooks. Prompt sim, pacote não |
| Frontend Design (`anthropics/skills`, ~208k★) | Skill oficial Anthropic de design frontend | **Instalada como texto** (`panel-frontend-design`); Impeccable segue referência principal |
| Webapp Testing (`anthropics/skills`) | Testes Playwright de webapp | **Instalada como texto** (`panel-webapp-testing`), sem os scripts Python |
| Vercel React Best Practices (`vercel-labs/agent-skills`, ~36k★) | Performance React/Next | **Ignorar.** Painel é HTML/CSS/JS puro, sem React (decisão registrada) |
| Grill Me (`mattpocock/skills`, MIT, ~348k★) | Interrogatório de requisitos | **Adaptar ideia.** Útil em decisão grande; nosso crítico já faz papel parecido |
| Find Skills (`vercel-labs/skills`, MIT, ~44k★) | Descobrir/instalar skills | **Já registrado acima:** descobrir sim, instalar só com leitura e commit fixado |
| Agent Browser | Automação de navegador p/ agentes | **Ignorar.** Já temos navegador próprio + Playwright; não localizar/instalar outro |
| TDD (`mattpocock/skills`, MIT) | Test-driven development | **Instalada como texto** (`panel-tdd`), sem scripts. Não é da Anthropic: `anthropics/skills` não tem tdd (404 verificado) |
| Improve Codebase Architecture (`mattpocock/skills`, MIT) | Refatoração guiada | **Instalada como texto** (`panel-architecture`). Também não é da Anthropic (404) |
| Skill Creator (`openai/codex`, Apache-2.0, ~139k★) | Criar skills no formato Codex | **Referência de formato.** Nossas custom skills já seguem SKILL.md |
| gstack (`garrytan/gstack`, MIT) | Stack de processo para agentes | **Ignorar como pacote** (custo alto de tokens/cerimônia, como o Andrey suspeitou). Guarda contra comando destrutivo e evidência na entrega já existem no nosso fluxo |

## Regras que ficam

1. **Uma skill de design por vez:** Impeccable é a referência; Hallmark e
   taste-skill são fonte de checklist.
2. **Prompt sim, hook/proxy/CLI não:** Ponytail e Caveman entram como texto
   adaptado; hooks, proxies e telemetria estão fora.
3. **Descobrir ≠ instalar:** instalação exige leitura prévia e commit fixado.
4. **Nada disso é dependência do app:** o painel entregue continua HTML/CSS/JS
   puro + backend local.
5. **yt-dlp fora:** download genérico não é função do painel.

Backend Rust usa crates públicas fixadas em `Cargo.lock`
(axum/tokio/reqwest/rusqlite etc.; ver `docs/DEPENDENCIES.md`) — isso é
dependência de build do exe, não rede/serviço externo em runtime além das
fontes oficiais e da checagem de update no GitHub acionada pelo operador.

## Avaliados em 2026-12-16

- **awesome-design-md** (VoltAgent, MIT): coleção de DESIGN.md imitando marcas. Nosso DESIGN.md já segue esse formato (overview, cores, tipografia, layout, elevação, formas, componentes, motion, do's/don'ts) com a paleta própria do Andrey — nada a copiar de marca alheia; só confirma o formato. Não instalar (npx/MCP desnecessários).
- **Decepticon** (BitterSecurity): agente autônomo de ataque/red team, stack pesada com Docker. Fora do escopo e contra as regras de segurança/dependência do projeto. Ignorar.
- **Uso como inspiração (decisão Andrey 2026-12-16)**: awesome-design-md serve como biblioteca de padrões de botões/organização, nunca de cores/marca. Referências curadas: Linear (um acento só e escasso, escada de superfícies, bordas hairline, estados de botão hover/pressed/focus, escala de espaçamento 4–48), Stripe/Notion (hierarquia e organização de conteúdo) — sempre filtrado pela paleta do Andrey e pelo Astryx antes de aplicar.
