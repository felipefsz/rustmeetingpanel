# Trabalho enxuto (Ponytail + disciplina Caveman, adaptados)

Andrey quer economia de tokens para rodar vários agentes. Clareza em português
continua obrigatória; o corte é em enchimento, não em conteúdo.

## Antes de escrever código (escada)
1. Precisa existir? Se não, não escreva.
2. O projeto já tem? Reuse primitiva do UI kit, função do servidor, token CSS.
3. A plataforma já faz? HTML/CSS/JS nativo, Rust stdlib (PowerShell é legado).
4. Dependência já vendorizada resolve? Use.
5. Só então escreva o mínimo, patch pequeno, sem duplicar.

## Comunicação
- Resposta curta: resultado, evidência, próximo passo. Sem recapitular o pedido.
- Não repetir o que o usuário já sabe; não listar opções descartadas sem motivo.
- Relatórios de subagente: pedir formato enxuto e estruturado, sem prosa.
- Erro/bloqueio: dizer direto, com o que falta. Nunca esconder limitação para
  parecer breve.

## Agentes
- Delegar pesquisa/tarefa fechada a subagente com brief curto e formato de
  retorno definido; trabalho principal continua em paralelo.
- Não instalar skill/hook/proxy externo sem leitura prévia e commit fixado
  (ver docs/EXTERNAL-REFERENCES.md no repo do painel).
- Nada de ferramenta de dev vira dependência do app entregue.
