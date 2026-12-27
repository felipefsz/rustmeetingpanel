# Regras de domínio (Andrey, 2026-12-14)

## Reuniões
- Comentários iniciais: 1 minuto, no meio de semana e no fim de semana.
- Celebração da morte de Jesus (Memorial): no dia da Celebração não há reunião,
  seja ela de meio de semana ou de fim de semana.

## Texto do ano e texto diário
- Texto do ano: rota `wol.jw.org/wol/api/v1/availability/document/yeartext`
  (ver JW-LIBRARY-NOTES.md) e também no livro *Examine as Escrituras*.
- *Examine as Escrituras* traz os textos diários e informa o dia da Celebração.
  Biblioteca WOL: `wol.jw.org/pt/wol/library/r5/lp-t/todas-as-publicações/brochuras-e-livretos/examine-as-escrituras`.
  Exemplos finder: docid 1102026212 par 3; docid 1102026203 par 6.
- No JW Library, com o *Examine* baixado, o texto do dia aparece na tela inicial.
- `jw.org/pt/testemunhas-de-jeova/celebracao/` informa a data da Celebração dos
  próximos anos no fim da página.

## Assembleias, congressos e congregações (hub.jw.org/meetings)
- `hub.jw.org/meetings/pt` com filtro de assembleias mostra datas de assembleias,
  congressos e dias de reunião de cada congregação.
- Congresso: o circuito aparece no cabeçalho do cartão de detalhe.
- Assembleia: circuitos geralmente têm duas partes, A e B (ex.: `CE-021 A`),
  visível no cartão de resultado e no detalhe.
- Congregação: alternar a busca entre endereço e congregação; pesquisar pelo nome
  e pelo ID entre parênteses. O ID pode permitir descobrir o circuito via API,
  se houver.

## Visita do superintendente de circuito
- Semana da visita do viajante: referência finder docid 1201038
  (`jw.org/finder?wtlocale=T&docid=1201038&srctype=wol&srcid=share`).

## Implicações para o painel
- Calendário precisa conhecer: dia da Celebração (suprime a reunião), semana da
  visita do viajante, assembleia/congresso do circuito (sem reunião local no fim
  de semana correspondente) e texto do ano/diário como conteúdo exibível.
- Fontes candidatas: rota yeartext, *Examine* via WOL/finder, página da
  Celebração e hub.jw.org/meetings (circuito/congregação configuráveis).

## Rotas verificadas (2026-12-14, públicas, sem login)

### hub.jw.org/meetings/api/
- `congregations?congregationName=<nome>` (mín. 3 letras): nome, guid e ID entre
  parênteses. Ex. Pacajus: Banguê (104836), Sul (98863), Central (10132), Leste (74799).
- `meeting-search` com `eventTypes` (congregation, assemblyWithCircuitOverseer,
  assemblyWithBranchRepresentative, convention, memorial) + bounds geográficos:
  dias/horários de reunião (inclusive futuros), assembleias com
  `circuitSectionName` (ex. "CE-016 A"), data/tema/local, congressos e memoriais.
  Sem bounds retorna 500; filtrar circuito no cliente; cachear (consultar raramente).
- `memorial`: data oficial da próxima Celebração (2027-03-22) e janela de exibição.

### Celebração (jw.org/pt/testemunhas-de-jeova/celebracao)
Datas no HTML: 2027 seg 22/mar, 2028 dom 9/abr, 2029 qui 29/mar. Backup de
conferência; preferir `api/memorial` + cache.

### Texto do ano / Examine
- `wol.jw.org/wol/api/v1/availability/document/yeartext` lista idiomas com
  finderUrl (docid atual 1102026800 = texto do ano 2026). Filtrar language "T".
- Examine 2026: docids mensais `11020262xx`; texto diário direto em
  `wol.jw.org/pt/wol/dt/r5/lp-t/AAAA/MM/DD`; JWPUB via
  `GETPUBMEDIALINKS?pub=es26&fileformat=JWPUB&langwritten=T`.
- `jw.org/finder` pode dar 404 fora do navegador; usar `wol.jw.org/wol/finder`.

### Plano de uso no painel
1. ✅ Configuração: buscar congregação por nome (ID no resultado),
   guardar guid/circuito e dias/horários oficiais como padrão editável.
2. Calendário: assembleia/congresso do circuito marca o fim de semana ✅;
   visita do viajante é marcação manual assistida ✅ (referência
   docid 1201038); Celebração (api/memorial) avisa, mas ainda **não
   suprime a reunião automaticamente** (pendente).
3. Conteúdo: texto do ano/diário exibíveis com atribuição, cache local,
   sem redistribuir. Consultas raras e cacheadas; painel funciona offline
   com o último dado bom.

## Estado de implementação

Implementado: comentários iniciais de 1 min nas duas reuniões (timeline);
aviso de Celebração/texto do ano/diário via `GET /api/calendar`
(memorial + yeartext + diário pt, cache local, offline com último dado);
**busca de congregação no hub** (`GET /api/congregations`, por nome,
com ID no resultado e conferência por guid; circuito/grupo A/B são
configuração do perfil, pois o hub não informa circuito na busca);
**assembleia/congresso no calendário** (hub `meeting-search` casando
circuito+grupo exatos, com data manual do perfil tendo precedência) e
**marcação da semana da visita do viajante** (por perfil, com
calendário no kit). Tudo por perfil de congregação (v2.5.0, ver abaixo).
Resta: **suprimir a reunião automaticamente no dia da Celebração**
(hoje o painel avisa; a supressão automática segue pendente).

### Varredura da API do hub (2026-12-15)
Chunks do app Angular conferidos: rotas públicas são só
`api/meeting-search`, `api/memorial`, `api/congregations`
(+ `congregations/<guid>`), `api/languages`, `api/analytics`,
`api/redirect`. Sem OpenAPI/swagger. `meeting-search` exige bounds
(`northEastLatitude/Longitude`, `southWestLatitude/Longitude`),
`eventTypes` repetido por tipo; resposta `items[]` com
`congregationMeetings` (dias/horários/endereço), `assemblies`
(`circuitSectionName`, data, local), `conventions` (início/fim, tema).
Congregação não informa circuito nem coordenadas na busca por nome —
circuito vem da API pública donate (bloco 34, abaixo) ou manual, que
sempre vence; bounds derivam da UF do circuito.

### Perfis de congregação (v2.5.0)
2+ congregações no mesmo PC: `state.profiles[]` + `activeProfileId`
(schema v10; migração automática do cadastro antigo para o 1º perfil).
Cada perfil guarda: nome/cor do avatar, congregação (guid/id/nome do
hub), circuito + grupo A/B, semana da visita do viajante, data do
congresso (1º dia; fim = +2, congresso é fim de semana de 3 dias),
data da assembleia, capas meio/fim de semana, cânticos iniciais do fim
de semana e horários manuais opcionais. Global (não por perfil): LAN,
OBS, tema, layout, atalhos, cache, oradores e mídias. Os campos planos
legados em `settings` espelham o perfil ativo (downgrade limpo).
Trocar de perfil com reunião ao vivo exige confirmação (gate 409 no
servidor) e nunca derruba a cena; cache do calendário é por perfil;
data manual de congresso/assembleia tem precedência sobre o hub, e a
assembleia do hub casa circuito+grupo exatos (CE-021A ≠ CE-021B).

Downgrade para 2.4 e volta: a 2.4 edita os campos planos legados; ao
voltar para a 2.5 o perfil guardado tem precedência e pode sobrescrever
essa edição — confira a congregação do perfil após um downgrade.

### Datas automáticas do hub + datas atípicas (v2.7.0 dev, 2026-12-16)
`GET /api/calendar` confere o hub todo dia (cache diário + entrada
negativa de 10 min em falha): Celebração (`api/memorial`), assembleia
do circuito+grupo e congresso (`meeting-search` por bounds da UF).
Cada data carrega **origem** (`source: hub|manual`), tema/texto
bíblico/local **quando o hub os envia** (campos lidos de forma
defensiva; ausente fica vazio, nunca inventado) e `hubStatus`
(`found|notFound|unavailable|notConfigured` + `checkedOn`) para a
configuração dizer "veio do site oficial" ou "não achei no site
oficial". Data manual continua tendo precedência; editar para longe
da data do hub pede confirmação na tela, limpar volta ao hub. Data
que já passou some da indicação (selo, `events`, `specialDates`).
**`calendar.specialDates[]`** é a forma consumível das datas
atípicas para o calendário de escolher semana (painel e mobile):
`{kind: memorial|convention|assembly|visit, date, endDate, label,
theme, scripture, venue, source}` em ISO; visita do viajante é
manual (o hub não publica) e vira segunda–domingo da semana. No
painel, selecionar uma data atípica no calendário avisa na hora
(notificação) e "Carregar semana" abre confirmação visível — fechar
fica na semana atual e mantém o aviso; o texto é o mesmo padrão do
congresso ("sem reunião local") para assembleia e Celebração.
O hub **não** fornece: semana da
visita, nem garante tema/texto da assembleia/congresso em toda
resposta; congresso vem por bounds da UF (sem filtro de circuito na
API), então a data manual pode corrigir um congresso de outra cidade.

### Circuito automático via donate (bloco 34, 2026-12-25)
A API pública do donate (`hub.jw.org/donate/api/`, sem login —
`countries` + `congregations/<countryGuid>/details/<guid>`, achada
nos chunks do donate.jw.org) informa o **circuito da congregação**:
Pacajus CE → `CE-015 A`, Miami FL (USA) → `FL-27`/`FL-62-S`, com
idioma, endereço e coordenadas do local de reunião. Ao escolher a
congregação nas configurações, o painel preenche circuito+grupo
automaticamente (`GET /api/congregations?details=…`), guarda
país/coordenadas no perfil e lista **opções**: assembleias do
próprio circuito (certas) e congressos possíveis ao redor (mesmo
idioma primeiro; o site não diz qual fim de semana é o da
congregação — tocar numa opção grava a data no perfil, como data
manual editável/limpável). Sem circuito no donate, as assembleias
vizinhas viram opções tocáveis que preenchem o circuito. **Manual
sempre vence**: campo/grupo e datas continuam editáveis, e falha de
rede não altera nada. Lógica USA: nome termina `(USA)`, circuito
`FL-27`/`FL-62-S`/`FL- 1` (sufixo é idioma, não grupo A/B), bounds
por estado (códigos colidem com UF: AL/MA/PA/SC — o país do perfil
decide) e congresso sem número (`West Palm Beach FL`, vários fins
de semana, variantes de idioma).
Catálogo WOL: atualização automática em segundo plano na
inicialização quando ausente/vencido (respeita `wolCatalogMode=off`
e o prazo em dias; catálogo fresco = zero rede; falha automática só
repete após 24 h), sem travar o boot.
Bug "formato da página do programa mudou" em semana atípica: a
listagem WOL era lida pegando o **primeiro** link de documento (o
regex `class="today"` no `<a>` nunca casava — a classe fica no
`<li>` pai); em semana especial outro artigo vem primeiro e o parser
do meio de semana recebia o artigo errado. Agora os candidatos são
ranqueados (contêiner `pub-mwb`/`docClass-106`, seção Vida e
Ministério, resto sem o estudo de A Sentinela) e tentados até um
interpretar como programa; semana futura sem apostila publicada dá
"não encontrada", não erro de formato. "Atualizar agora" também
recarregava a semana **atual** em vez da selecionada (o "tentar
novamente" repetia a semana certa); agora atualiza a semana ativa.

## Fluxo 2.7.0
- Temporizador inicial regressivo padrão 5 min (configurável/auto hub ou manual) → capa ↔ texto do ano em loop configurável (fundo branco, sem logo) → cântico → comentários iniciais automáticos; finais manuais só com o estudo contando ou concluído (estudo pulado/preparado não libera, em servidor/painel/remote/app), comentários entram na conta do ritmo; estudo bíblico igual aos outros, sem absorção pelos finais.
- Áudio único eleito painel×overlay; selecionar ≠ atualizar (Exibir vira Atualizar); remote guiado 1:1 no operar.
