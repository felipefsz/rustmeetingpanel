# Spike: Slint × egui × iced (app desktop Rust sem WebView)

Data: 2026-12-19. Spike descartável, fora do repo de produção
(`~/app-rust-spike/{egui,slint,iced}-app`, só o código-fonte ficou; `target/`
apagado). `/tmp` não serviu: tmpfs de 512 MB.

## Telinha (a mesma nos três)

Título "Meeting Panel", linha de status, botões **Abrir painel** e
**Reiniciar servidor** (mudam o status), checkbox de tema claro/escuro e lista
rolável de 20 itens. Features e profile release **padrão** dos três crates
(sem LTO, sem `strip` no profile, sem otimização de tamanho).

Versões resolvidas (pinadas pela API conhecida, não necessariamente as
últimas): `eframe 0.29.1`, `slint 1.19.1`, `iced 0.13.1`. Rust 1.100.1.

## Números

Ambiente: VM Linux com cota de ~1,5 CPU (throttling forte) — tempos absolutos
inflados vs. um PC real; vale a **proporção** entre eles. Builds limpos em
sequência, `-j 3`, dependências já baixadas (`cargo fetch` antes: egui 35 s,
slint 35 s, iced 16 s).

| Métrica | egui (eframe) | Slint | iced |
|---|---|---|---|
| Build limpo release | **7m38s** | 13m20s | 8m20s |
| Rebuild incremental (touch no `main.rs`) | **6 s** | 15 s | 25 s |
| Binário release | 15,2 MiB | 30,4 MiB | 16,6 MiB |
| Binário com `strip` manual | **11,1 MiB** | 23,2 MiB | 11,7 MiB |
| RAM idle (RSS, Xvfb) | **~108 MiB** | ~143 MiB | não mediu (ver abaixo) |
| Linhas da tela (`src/main.rs`) | **56** | 74 | 68 |
| Crates compilados / pacotes no lock | 230 / 390 | 347 / 543 | 277 / 412 |
| Compilou no ambiente? | sim | sim (1 warning) | sim |

## RAM idle: como foi (e o limite)

Sem display nem compositor Wayland na VM. Rodou em **Xvfb** (GL por software,
Mesa/llvmpipe — infla o RSS dos três; em GPU real tende a ser menor). Faltava
`libxkbcommon-x11` no ambiente (os três usam winit e paniquearam ao abrir);
contornado com um stub local de 4 símbolos só para a medição (teclado XKB não
afeta o idle). RSS lido de `/proc/<pid>/status` após 8 s.

- **iced não subiu headless**: panic no wgpu (`wgpu-core … Option::unwrap()`
  em `instance.rs`) — nenhum adaptador Vulkan/GL disponível no Xvfb, mesmo com
  `WGPU_BACKEND=gl`. RAM idle dele ficou **sem medição** neste ambiente. Isso é
  dado: com o renderer padrão (wgpu), ele depende de GPU/driver funcionais; a
  alternativa seria o feature `tiny-skia` (CPU), não testado aqui.
- egui (glow/OpenGL) e Slint (femtovg/OpenGL) subiram no GL por software.

## Observações da tela

- **egui**: o mais curto. Tema claro/escuro é 1 linha (`ctx.set_visuals`);
  lista e botões triviais no modo imediato. Visual é o "cara de egui" padrão —
  chegar perto do Astryx exigiria estilizar tudo na mão.
- **Slint**: UI declarativa em DSL dentro de `slint!{}` + callbacks com
  `Weak` no Rust. Os `std-widgets` não seguem o tema sozinhos nesta telinha:
  cor de fundo/texto foi condicional manual por widget. Warning de deprecação:
  `slint!` sem `#[edition]` (comportamento até 1.19 não aplicado). Binário e
  build ~2× os outros — mais dependências (texto/ICU, renderer).
- **iced**: boilerplate Elm (Message/update/view/theme), mas tema
  claro/escuro é nativo (`Theme::Dark/Light`) e a view é só Rust. Rebuild
  incremental o mais lento dos três (link maior).

## Leitura para o Meeting Panel

Nos critérios medidos (build, tamanho, RAM, LOC), **egui vence em tudo**;
iced fica perto no tamanho, mas o wgpu é um risco em máquina sem GPU/driver
ok; Slint custa ~2× em build/binário/RAM nesta configuração padrão — o que ele
entrega em troca (UI declarativa, visual mais "produto", caminho mobile) não
aparece nestes números e precisa ser pesado à parte. Nenhum dos três foi
testado no Windows aqui; tamanho/RAM lá podem diferir.
