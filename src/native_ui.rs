//! Janela nativa Slint (feature `native`, flag `--native`): paridade
//! com o /app web — 4 abas (Início, Parear, Servidor, Mais), mesmas
//! APIs localhost-only, design do ui-kit claro/escuro, animações sem
//! bounce, acessibilidade (roles/labels, contraste AA da paleta,
//! status nunca só por cor). Web/WebView intactos: isto é a casca
//! nativa ao lado, sem WebView.
//!
//! Arquitetura: a janela é o processo pai/supervisor. Uma thread de
//! comandos serializada (mpsc) executa tudo — subir/reiniciar/parar o
//! filho e as chamadas HTTP cruas de `native_client` (TCP std,
//! 127.0.0.1 literal, header de ação, timeouts, teto de corpo,
//! handshake /api/health com versão). View-model é parseado fora da
//! UI e aplicado via `Weak::upgrade_in_event_loop`; geração
//! anti-evento-velho descarta resultado de antes de um
//! restart/shutdown/handoff. Em handoff (self-update relançou fora do
//! supervisor) nenhuma ação opera o servidor alheio.
//!
//! Barra de título própria integrada (`no-frame` + `WindowMoveArea`):
//! logo B + nome, captions estilo Microsoft (minimizar/maximizar-
//! restaurar/fechar, tooltip, leitor de tela; fora da ordem de Tab
//! como na barra do sistema — Alt+F4/Alt+Espaço seguem do SO),
//! arrastar pela barra e pelo hero (fora dos controles), clique
//! duplo maximiza/restaura, resize pelas bordas (suspenso sobre os
//! captions e maximizado, para o canto do fechar ser do fechar).
//! Sem foco da janela, barra/logo/captions esmaecem. Fechar segue a
//! regra da bandeja abaixo, igual ao fechamento pelo SO: com
//! bandeja o rótulo diz "Fechar (continua na bandeja)" e a primeira
//! vez mostra um aviso único (persistido nas prefs) antes de esconder.
//!
//! Bandeja: `SystemTrayIcon` do próprio Slint (feature `system-tray`),
//! no mesmo event loop — menu Mostrar janela / Abrir painel /
//! Reiniciar servidor / Sair. No Linux depende de StatusNotifier
//! (ksni); sem ele, a janela segue funcionando e fechar a janela
//! encerra (documentado no plano).

use crate::native_client;
use crate::supervisor::{Config, Identity, StartError, Status, Supervisor};
use serde_json::{json, Value};
use slint::{ComponentHandle, ModelRc, SharedString, VecModel};
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, AtomicU8, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;

// allow(unsafe_code) SÓ no código gerado pela macro do Slint (ela
// emite allow próprio, que deny/forbid do crate rejeitaria). O
// código escrito à mão neste arquivo continua sob deny(unsafe_code).
#[allow(unsafe_code)]
mod ui {
    slint::slint! {
        #[edition = "1.19"]
        import { AboutSlint, Palette } from "std-widgets.slint";

        // Janela ativa/inativa p/ esmaecer a barra de título. O Slint
        // 1.19 não expõe callback de ativação da janela; quem recebe
        // FocusIn/FocusOut(WindowActivation) é o item focado, então
        // cada FocusScope daqui reporta nesse global. Limite: com o
        // foco num TextInput (sem focus-lost com razão), o esmaecer
        // pode não disparar até o próximo foco num controle daqui.
        global WinActivity {
            in-out property <bool> active: true;
        }

        // Tooltip dos captions, desenhado na janela (overlay no fim
        // da AppWindow): o Tooltip do Slint ancora no ponteiro sem
        // clamp e cortava "Fechar (continua na bandeja)" no canto.
        // Aqui ele alinha à direita do botão e nunca vaza da janela.
        global CaptionTip {
            in-out property <string> text: "";
            // Distância da borda direita da janela à do botão (dono).
            in-out property <length> right: 0px;
        }

        // Tokens do ui-kit web (/app: mobile-kit.css + ui-kit.css), claro e
        // escuro, paleta intocável. Raio editorial 2 / interno 4 / elemento 8,
        // botões 44px (primário 48), press scale .975 em 90ms, transições
        // 150–240ms ease-out — sem bounce, como no web.
        export struct DeviceItem {
            id: string,
            name: string,
            badge: string,
            meta: string,
        }
        export struct SceneItem {
            name: string,
        }

        component Icon inherits Path {
            in property <string> d;
            in property <color> tint;
            in property <length> size: 20px;
            in property <length> weight: 1.8px;
            width: root.size;
            height: root.size;
            viewbox-x: 0;
            viewbox-y: 0;
            viewbox-width: 24;
            viewbox-height: 24;
            commands: root.d;
            stroke: root.tint;
            stroke-width: root.weight;
            fill: transparent;
        }

        component KitButton inherits Rectangle {
            in property <string> text;
            in property <string> label;
            in property <string> icon;
            in property <bool> primary: false;
            in property <bool> danger: false;
            in property <bool> filled-danger: false;
            in property <bool> dark: false;
            in property <bool> enabled: true;
            in property <bool> small: false;
            in property <bool> toggle-on: false;
            in property <bool> checkable: false;
            in property <float> fs: 1;
            callback clicked();
            property <color> ink: root.dark ? #f4f1ea : #292929;
            property <color> line: root.dark ? #485150 : #d9d5cf;
            property <color> accent: root.dark ? #b8d4d2 : #2a6b77;
            property <color> danger-ink: root.dark ? #cf9f9c : #942924;
            property <color> fg: root.primary || root.filled-danger ? #ffffff : root.danger ? root.danger-ink : root.ink;
            height: root.primary ? 48px : root.small ? 40px : 44px;
            border-radius: 4px;
            border-width: focus.has-focus ? 2px : 1px;
            border-color: focus.has-focus ? root.accent
                : root.primary ? #2a6b77
                : root.toggle-on ? root.accent
                : root.danger ? (root.dark ? #7a4a45 : #d8aca6) : root.line;
            background: root.filled-danger
                ? (touch.pressed ? #7c211c : touch.has-hover ? #a5342e : #942924)
                : root.primary
                ? (touch.pressed ? #2a5f69 : touch.has-hover ? #407a84 : #2a6b77)
                : root.toggle-on
                    ? (touch.pressed ? (root.dark ? #2f4a4c : #d7e5e6)
                        : touch.has-hover ? (root.dark ? #2b4446 : #dde9ea)
                        : (root.dark ? #263e40 : #e7f0f1))
                : root.danger
                    ? (touch.pressed ? (root.dark ? #54302d : #f0d5d1)
                        : touch.has-hover ? (root.dark ? #452827 : #f7e7e5)
                        : (root.dark ? #2b3030 : #fbfaf8))
                    : (touch.pressed ? (root.dark ? #3a4140 : #e9e6df)
                        : touch.has-hover ? (root.dark ? #333938 : #f0eee8)
                        : (root.dark ? #2b3030 : #fbfaf8));
            opacity: root.enabled ? 1 : 0.5;
            transform-scale: touch.pressed && root.enabled ? 0.975 : 1;
            animate background { duration: 150ms; easing: ease-out; }
            animate transform-scale { duration: 90ms; easing: ease-out; }
            accessible-role: button;
            accessible-label: root.label == "" ? root.text : root.label;
            accessible-enabled: root.enabled;
            accessible-checkable: root.checkable;
            accessible-checked: root.toggle-on;
            accessible-action-default => { if (root.enabled) { root.clicked(); } }
            focus := FocusScope {
                enabled: root.enabled;
                focus-gained(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = true; }
                }
                focus-lost(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = false; }
                }
                key-pressed(event) => {
                    if (event.text == " " || event.text == "\n") {
                        root.clicked();
                        return accept;
                    }
                    return reject;
                }
            }
            touch := TouchArea {
                enabled: root.enabled;
                mouse-cursor: root.enabled ? pointer : default;
                clicked => { root.clicked(); }
            }
            HorizontalLayout {
                alignment: center;
                spacing: 8px;
                padding-left: 12px;
                padding-right: 12px;
                if root.icon != "": VerticalLayout {
                    alignment: center;
                    Icon { d: root.icon; tint: root.fg; size: root.small ? 18px : 20px; }
                }
                VerticalLayout {
                    alignment: center;
                    Text {
                        text: root.text;
                        font-size: (root.small ? 13.5px : 15px) * root.fs;
                        font-weight: 650;
                        color: root.fg;
                        horizontal-alignment: center;
                        overflow: elide;
                    }
                }
            }
        }

        // Segmentado (Astryx): trilho + segmento selecionado com borda de
        // acento e texto — seleção nunca é só cor (accessible-checked).
        component SegButton inherits Rectangle {
            in property <string> text;
            in property <bool> selected: false;
            in property <bool> dark: false;
            in property <float> fs: 1;
            in property <bool> enabled: true;
            callback clicked();
            height: 44px;
            opacity: root.enabled ? 1 : 0.55;
            animate opacity { duration: 150ms; easing: ease-out; }
            border-radius: 4px;
            border-width: focus.has-focus ? 2px : 1px;
            border-color: focus.has-focus || root.selected
                ? (root.dark ? #b8d4d2 : #2a6b77) : transparent;
            // Escolhido = thumb preenchido teal-soft + borda accent;
            // foco = borda 2px. Um nunca se confunde com o outro.
            background: root.selected ? (root.dark ? #263e40 : #e7f0f1)
                : touch.has-hover ? (root.dark ? #333938 : #f0eee8) : transparent;
            animate background { duration: 150ms; easing: ease-out; }
            accessible-role: radio-button;
            accessible-label: root.text;
            accessible-enabled: root.enabled;
            accessible-checkable: true;
            accessible-checked: root.selected;
            accessible-action-default => { if (root.enabled) { root.clicked(); } }
            focus := FocusScope {
                enabled: root.enabled;
                focus-gained(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = true; }
                }
                focus-lost(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = false; }
                }
                key-pressed(event) => {
                    if (event.text == " " || event.text == "\n") {
                        root.clicked();
                        return accept;
                    }
                    return reject;
                }
            }
            touch := TouchArea {
                enabled: root.enabled;
                mouse-cursor: root.enabled ? pointer : default;
                clicked => { root.clicked(); }
            }
            Text {
                text: root.text;
                font-size: 14px * root.fs;
                font-weight: root.selected ? 750 : 600;
                color: root.selected ? (root.dark ? #b8d4d2 : #2a6b77)
                    : (root.dark ? #f4f1ea : #292929);
                horizontal-alignment: center;
                vertical-alignment: center;
                overflow: elide;
            }
        }

        component SegTrack inherits Rectangle {
            in property <bool> dark: false;
            height: 52px;
            border-radius: 8px;
            border-width: 1px;
            border-color: root.dark ? #485150 : #d9d5cf;
            background: root.dark ? #2b3030 : #fbfaf8;
            accessible-role: radio-group;
            HorizontalLayout {
                padding: 4px;
                spacing: 4px;
                @children
            }
        }

        component Card inherits Rectangle {
            in property <string> title;
            in property <string> icon;
            in property <int> tone: 0; // 0 teal, 1 gold, 2 wine
            in property <bool> dark: false;
            in property <float> fs: 1;
            background: root.dark ? #222627 : #ffffff;
            border-width: 1px;
            border-color: root.dark ? #485150 : #d9d5cf;
            border-radius: 2px;
            drop-shadow-blur: 18px;
            drop-shadow-color: root.dark ? #00000059 : #29292912;
            drop-shadow-offset-y: 6px;
            animate background { duration: 240ms; easing: ease-out; }
            accessible-role: region;
            accessible-label: root.title;
            VerticalLayout {
                Rectangle {
                    height: 2px;
                    background: root.tone == 1 ? #ab7800 : root.tone == 2 ? #942924 : #2a6b77;
                }
                VerticalLayout {
                    padding: 14px;
                    spacing: 10px;
                    alignment: start;
                    HorizontalLayout {
                        spacing: 8px;
                        Rectangle {
                            width: 32px;
                            height: 32px;
                            border-radius: 4px;
                            background: root.tone == 1 ? (root.dark ? #3a2f14 : #f7f0dc)
                                : root.tone == 2 ? (root.dark ? #452827 : #f7e7e5)
                                : (root.dark ? #263e40 : #e7f0f1);
                            Icon {
                                x: 7px;
                                y: 7px;
                                size: 18px;
                                d: root.icon;
                                tint: root.tone == 1 ? (root.dark ? #e3c878 : #7a5600)
                                    : root.tone == 2 ? (root.dark ? #cf9f9c : #942924)
                                    : (root.dark ? #b8d4d2 : #2a6b77);
                            }
                        }
                        VerticalLayout {
                            alignment: center;
                            Text {
                                text: root.title;
                                font-size: 12px * root.fs;
                                font-weight: 700;
                                letter-spacing: 1.2px;
                                color: root.dark ? #c3c9c6 : #5d5952;
                                accessible-role: AccessibleRole.text;
                                accessible-label: root.title;
                            }
                        }
                    }
                    @children
                }
            }
        }

        component Msg inherits Text {
            in property <bool> dark: false;
            in property <float> fs: 1;
            font-size: 13.5px * root.fs;
            color: root.dark ? #c3c9c6 : #5d5952;
            wrap: word-wrap;
            accessible-role: AccessibleRole.text;
            accessible-label: self.text;
            accessible-live-region: polite;
        }

        component Field inherits VerticalLayout {
            in property <string> label;
            in-out property <string> value;
            in property <string> placeholder;
            in property <bool> password: false;
            in property <bool> dark: false;
            in property <bool> enabled: true;
            in property <float> fs: 1;
            callback edited();
            spacing: 5px;
            opacity: root.enabled ? 1 : 0.55;
            animate opacity { duration: 150ms; easing: ease-out; }
            Text {
                text: root.label;
                font-size: 13px * root.fs;
                font-weight: 650;
                color: root.dark ? #c3c9c6 : #5d5952;
            }
            Rectangle {
                height: 44px;
                border-radius: 4px;
                border-width: input.has-focus ? 2px : 1px;
                border-color: input.has-focus ? (root.dark ? #b8d4d2 : #2a6b77)
                    : (root.dark ? #485150 : #d9d5cf);
                background: root.dark ? #2b3030 : #fbfaf8;
                animate border-color { duration: 150ms; easing: ease-out; }
                if root.value == "": Text {
                    x: 12px;
                    width: parent.width - 24px;
                    height: parent.height;
                    text: root.placeholder;
                    font-size: 14.5px * root.fs;
                    color: root.dark ? #9aa39f : #7a756c;
                    vertical-alignment: center;
                    overflow: elide;
                    accessible-role: none;
                }
                input := TextInput {
                    x: 12px;
                    width: parent.width - 24px;
                    height: parent.height;
                    text <=> root.value;
                    enabled: root.enabled;
                    input-type: root.password ? InputType.password : InputType.text;
                    font-size: 14.5px * root.fs;
                    color: root.dark ? #f4f1ea : #292929;
                    vertical-alignment: center;
                    accessible-label: root.label;
                    accessible-placeholder-text: root.placeholder;
                    edited => { root.edited(); }
                }
            }
        }

        component CheckRow inherits Rectangle {
            in property <string> text;
            in-out property <bool> checked: false;
            in property <bool> dark: false;
            in property <bool> enabled: true;
            in property <float> fs: 1;
            callback toggled();
            height: 48px;
            border-radius: 4px;
            background: touch.has-hover && root.enabled
                ? (root.dark ? #333938 : #f0eee8) : transparent;
            opacity: root.enabled ? 1 : 0.5;
            animate background { duration: 150ms; easing: ease-out; }
            accessible-role: checkbox;
            accessible-label: root.text;
            accessible-checkable: true;
            accessible-checked: root.checked;
            accessible-enabled: root.enabled;
            accessible-action-default => {
                if (root.enabled) { root.checked = !root.checked; root.toggled(); }
            }
            focus := FocusScope {
                enabled: root.enabled;
                focus-gained(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = true; }
                }
                focus-lost(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = false; }
                }
                key-pressed(event) => {
                    if (event.text == " " || event.text == "\n") {
                        root.checked = !root.checked;
                        root.toggled();
                        return accept;
                    }
                    return reject;
                }
            }
            touch := TouchArea {
                enabled: root.enabled;
                mouse-cursor: root.enabled ? pointer : default;
                clicked => { root.checked = !root.checked; root.toggled(); }
            }
            HorizontalLayout {
                spacing: 10px;
                padding-left: 6px;
                VerticalLayout {
                    alignment: center;
                    Rectangle {
                        width: 22px;
                        height: 22px;
                        border-radius: 4px;
                        border-width: focus.has-focus ? 2px : 1px;
                        border-color: root.checked ? #2a6b77 : (root.dark ? #485150 : #d9d5cf);
                        background: root.checked ? #2a6b77 : (root.dark ? #2b3030 : #fbfaf8);
                        animate background { duration: 150ms; easing: ease-out; }
                        if root.checked: Icon {
                            x: 3px;
                            y: 3px;
                            size: 16px;
                            d: "M4 12.5l5 5L20 6.5";
                            tint: #ffffff;
                        }
                    }
                }
                VerticalLayout {
                    alignment: center;
                    Text {
                        text: root.text;
                        font-size: 14.5px * root.fs;
                        font-weight: 650;
                        color: root.dark ? #f4f1ea : #292929;
                    }
                }
            }
        }

        component Seal inherits Rectangle {
            in property <string> text;
            in property <color> dot: #2e7d4f;
            in property <bool> show-dot: true;
            in property <bool> filled: false;
            in property <bool> gold: false;
            in property <bool> dark: false;
            in property <float> fs: 1;
            // Altura acompanha a fonte grande; largura pode encolher
            // até elidir (estreito/fonte grande) em vez de vazar —
            // o texto inteiro segue no accessible-label.
            height: 26px * root.fs;
            min-width: 0px;
            border-radius: self.height / 2;
            border-width: 1px;
            border-color: root.filled ? #942924 : root.gold ? #ab7800
                : (root.dark ? #485150 : #d9d5cf);
            background: root.filled ? #942924
                : root.gold ? (root.dark ? #3a2f14 : #f7f0dc)
                : (root.dark ? #222627 : #ffffff);
            animate background { duration: 240ms; easing: ease-out; }
            HorizontalLayout {
                padding-left: 9px;
                padding-right: 9px;
                spacing: 6px;
                alignment: center;
                if root.show-dot: VerticalLayout {
                    alignment: center;
                    Rectangle {
                        width: 10px;
                        height: 10px;
                        border-radius: 5px;
                        background: root.dot;
                        animate background { duration: 240ms; easing: ease-out; }
                    }
                }
                VerticalLayout {
                    alignment: center;
                    Text {
                        text: root.text;
                        font-size: 11.5px * root.fs;
                        font-weight: 700;
                        overflow: elide;
                        color: root.filled ? #ffffff
                            : root.dark ? #f4f1ea : #292929;
                        accessible-role: AccessibleRole.text;
                        accessible-label: root.text;
                        accessible-live-region: polite;
                    }
                }
            }
        }

        component TabButton inherits Rectangle {
            in property <string> text;
            in property <string> icon;
            in property <bool> selected: false;
            in property <bool> dark: false;
            in property <float> fs: 1;
            callback clicked();
            height: 52px;
            border-radius: 8px;
            border-width: focus.has-focus ? 2px : 0px;
            border-color: root.dark ? #b8d4d2 : #2a6b77;
            // Thumb teal-soft do selecionado (estilo web), faixa
            // embaixo com contraste >= 3:1 nos dois temas.
            background: root.selected ? (root.dark ? #263e40 : #e7f0f1)
                : touch.has-hover ? (root.dark ? #2b3030 : #f0eee8) : transparent;
            animate background { duration: 150ms; easing: ease-out; }
            accessible-role: tab;
            accessible-label: root.text;
            accessible-checkable: true;
            accessible-checked: root.selected;
            accessible-action-default => { root.clicked(); }
            focus := FocusScope {
                focus-gained(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = true; }
                }
                focus-lost(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = false; }
                }
                key-pressed(event) => {
                    if (event.text == " " || event.text == "\n") {
                        root.clicked();
                        return accept;
                    }
                    return reject;
                }
            }
            touch := TouchArea {
                mouse-cursor: pointer;
                clicked => { root.clicked(); }
            }
            VerticalLayout {
                alignment: center;
                spacing: 3px;
                HorizontalLayout {
                    alignment: center;
                    Icon {
                        d: root.icon;
                        size: 21px;
                        tint: root.selected ? (root.dark ? #b8d4d2 : #2a6b77)
                            : (root.dark ? #c3c9c6 : #5d5952);
                    }
                }
                Text {
                    text: root.text;
                    font-size: 12px * root.fs;
                    font-weight: root.selected ? 750 : 600;
                    color: root.selected ? (root.dark ? #b8d4d2 : #2a6b77)
                        : (root.dark ? #c3c9c6 : #5d5952);
                    horizontal-alignment: center;
                }
                HorizontalLayout {
                    alignment: center;
                    Rectangle {
                        width: 26px;
                        height: 3px;
                        border-radius: 2px;
                        background: root.selected
                            ? (root.dark ? #b8d4d2 : #2a6b77) : transparent;
                        animate background { duration: 180ms; easing: ease-out; }
                    }
                }
            }
        }

        component StepRow inherits HorizontalLayout {
            in property <string> n;
            in property <string> text;
            in property <bool> done: false;
            in property <bool> dark: false;
            in property <float> fs: 1;
            spacing: 9px;
            VerticalLayout {
                alignment: start;
                Rectangle {
                    width: 22px;
                    height: 22px;
                    border-radius: 11px;
                    background: root.done ? #2a6b77 : (root.dark ? #263e40 : #e7f0f1);
                    animate background { duration: 180ms; easing: ease-out; }
                    Text {
                        text: root.done ? "✓" : root.n;
                        font-size: 12px;
                        font-weight: 800;
                        color: root.done ? #ffffff : (root.dark ? #b8d4d2 : #2a6b77);
                        horizontal-alignment: center;
                        vertical-alignment: center;
                    }
                }
            }
            Text {
                text: root.text;
                font-size: 13.5px * root.fs;
                font-weight: root.done ? 650 : 500;
                color: root.done ? (root.dark ? #f4f1ea : #292929)
                    : (root.dark ? #c3c9c6 : #5d5952);
                wrap: word-wrap;
                accessible-role: AccessibleRole.text;
                accessible-label: root.text;
            }
        }

        // Rolagem com calha visível e thumb com contraste (a do
        // std-widgets é 2px sem calha). Padding-bottom reserva a
        // altura da tab bar flutuante + 16px: nada fica cortado
        // atrás da barra no fim da rolagem, em nenhuma aba.
        component KitScroll inherits Rectangle {
            in property <bool> dark: false;
            in property <length> max-content: 10000px;
            in property <length> bottom-pad: 96px;
            in-out property <length> content-y <=> flick.content-y;
            flick := Flickable {
                width: parent.width - 14px;
                height: parent.height;
                content-width: self.width;
                content-height: inner.preferred-height;
                mouse-drag-pan-enabled: false;
                inner := VerticalLayout {
                    width: min(flick.width, root.max-content);
                    x: (flick.width - self.width) / 2;
                    padding: 14px;
                    padding-bottom: root.bottom-pad;
                    spacing: 12px;
                    alignment: start;
                    @children
                }
            }
            if flick.content-height > flick.height: track := Rectangle {
                x: parent.width - 11px;
                y: 6px;
                width: 7px;
                height: parent.height - 12px;
                border-radius: 4px;
                background: root.dark ? #2b3030 : #e9e6df;
                accessible-role: none;
                Rectangle {
                    width: parent.width;
                    border-radius: 4px;
                    height: max(40px, parent.height * flick.height / flick.content-height);
                    y: (parent.height - self.height) * (-flick.content-y)
                        / max(1px, flick.content-height - flick.height);
                    background: root.dark ? #7fa8a3 : #577375;
                }
                TouchArea {
                    function jump(my: length) {
                        flick.content-y = -max(0px, min(
                            flick.content-height - flick.height,
                            my / track.height * (flick.content-height - flick.height)));
                    }
                    pointer-event(event) => {
                        if (event.button == PointerEventButton.left
                            && event.kind == PointerEventKind.down) {
                            self.jump(self.mouse-y);
                        }
                    }
                    moved => { if (self.pressed) { self.jump(self.mouse-y); } }
                }
            }
        }

        // Logo B (brand/logo-cor.svg) desenhada em código, grade 64:
        // tela/base ink no claro, paper no escuro, faixas das seções.
        component LogoB inherits Rectangle {
            in property <length> size: 20px;
            in property <bool> dark: false;
            width: root.size;
            height: root.size;
            property <length> u: root.size / 64;
            Rectangle { x: 7 * root.u; y: 10 * root.u; width: 50 * root.u; height: 36 * root.u; border-radius: 7 * root.u; background: root.dark ? #f6f5f2 : #292929; }
            Rectangle { x: 15 * root.u; y: 17 * root.u; width: 34 * root.u; height: 6 * root.u; border-radius: 3 * root.u; background: #2a6b77; }
            Rectangle { x: 15 * root.u; y: 27 * root.u; width: 24 * root.u; height: 6 * root.u; border-radius: 3 * root.u; background: #ab7800; }
            Rectangle { x: 15 * root.u; y: 37 * root.u; width: 29 * root.u; height: 6 * root.u; border-radius: 3 * root.u; background: #942924; }
            Rectangle { x: 25 * root.u; y: 50 * root.u; width: 14 * root.u; height: 4 * root.u; border-radius: 2 * root.u; background: root.dark ? #f6f5f2 : #292929; }
            accessible-role: none;
        }

        // Botão de caption estilo Microsoft: 46px de largura, rente ao
        // topo/canto, glifo 16px/traço 1,3 centrado; fechar acende no
        // wine da paleta (não um vermelho novo). Tokens Astryx (MIT,
        // valores copiados como no resto do projeto — sem dependência
        // nova; atribuição em THIRD-PARTY-NOTICES.md): véu de hover =
        // tinta a 11%, pressionado a 18% (--ui-hover/--ui-pressed),
        // duração rápida 140ms, press do glifo em 90ms sem bounce,
        // raio interno 4px no anel de foco. Fora da ordem de Tab e do
        // foco por clique, como os captions do sistema (Alt+F4 e
        // Alt+Espaço continuam do SO); leitor de tela alcança por
        // role+label+ação padrão, e o tooltip mostra o mesmo rótulo.
        // Sem foco da janela o glifo esmaece (hover do fechar segue
        // aceso: é affordance, não estado).
        component CaptionButton inherits Rectangle {
            in property <string> glyph;
            in property <string> label;
            in property <bool> dark: false;
            in property <bool> close: false;
            out property <bool> hovered: touch.has-hover;
            in property <length> tip-right: 0px;
            callback clicked();
            width: 46px;
            background: root.close
                ? (touch.pressed ? #7c211c : touch.has-hover ? #942924 : transparent)
                : (touch.pressed ? (root.dark ? #f4f1ea.with-alpha(0.18) : #292929.with-alpha(0.18))
                    : touch.has-hover ? (root.dark ? #f4f1ea.with-alpha(0.11) : #292929.with-alpha(0.11)) : transparent);
            animate background { duration: 140ms; easing: ease-out; }
            accessible-role: button;
            accessible-label: root.label;
            accessible-action-default => { root.clicked(); }
            focus := FocusScope {
                focus-on-tab-navigation: false;
                focus-on-click: false;
                focus-gained(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = true; }
                }
                focus-lost(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = false; }
                }
                key-pressed(event) => {
                    if (event.text == " " || event.text == "\n") {
                        root.clicked();
                        return accept;
                    }
                    return reject;
                }
            }
            // Foco visível sem deslocar o glifo: anel interno de acento.
            if focus.has-focus: Rectangle {
                x: 3px; y: 3px;
                width: parent.width - 6px; height: parent.height - 6px;
                border-radius: 4px;
                border-width: 2px;
                border-color: root.dark ? #b8d4d2 : #2a6b77;
                background: transparent;
            }
            touch := TouchArea {
                clicked => {
                    if (CaptionTip.right == root.tip-right) {
                        CaptionTip.text = "";
                    }
                    root.clicked();
                }
            }
            Icon {
                x: (parent.width - self.width) / 2;
                y: (parent.height - self.height) / 2;
                size: 16px;
                weight: 1.3px;
                d: root.glyph;
                tint: root.close && (touch.has-hover || touch.pressed)
                    ? #ffffff
                    : (root.dark ? #f4f1ea : #292929)
                        .with-alpha(WinActivity.active ? 1 : 0.45);
                animate tint { duration: 140ms; easing: ease-out; }
                transform-scale: touch.pressed ? 0.9 : 1;
                animate transform-scale { duration: 90ms; easing: ease-out; }
            }
            // Tooltip após 500ms de hover (delay do sistema), some
            // ao sair/pressionar. Quem desenha é o overlay da janela.
            Timer {
                interval: 500ms;
                running: touch.has-hover && !touch.pressed;
                triggered => {
                    CaptionTip.text = root.label;
                    CaptionTip.right = root.tip-right;
                }
            }
            changed hovered => {
                if (!root.hovered && CaptionTip.right == root.tip-right) {
                    CaptionTip.text = "";
                }
            }
        }

        export component Tray inherits SystemTrayIcon {
            tooltip: "Meeting Panel";
            title: "Meeting Panel";
            in property <image> icon-image;
            icon: root.icon-image;
            callback show-window();
            callback open-panel();
            callback restart-server();
            callback quit();
            Menu {
                MenuItem { title: "Mostrar janela"; activated => { root.show-window(); } }
                MenuItem { title: "Abrir painel"; activated => { root.open-panel(); } }
                MenuItem { title: "Reiniciar servidor"; activated => { root.restart-server(); } }
                MenuItem { title: "Sair"; activated => { root.quit(); } }
            }
        }

        export component AppWindow inherits Window {
            title: "Meeting Panel";
            // Barra de título própria integrada (transparente sobre o
            // papel do app): sem decoração do SO, resize pelas bordas
            // (6px, backend winit) e arrastar pela WindowMoveArea.
            // No Windows o winit mantém WS_CAPTION/MAXIMIZEBOX, então
            // Aero Snap, Win+setas e Alt+Espaço seguem do sistema.
            no-frame: true;
            // Resize pelas bordas, mas nunca sobre os captions: o
            // backend winit engole o press a <=6px da borda como
            // resize, o que roubaria o canto superior-direito do
            // fechar (Fitts). Com o mouse sobre um caption — ou
            // maximizado, quando não há resize — a borda some e o
            // clique é do botão. Limite conhecido: chegar ao canto
            // e clicar sem nenhum movimento intermediário ainda pode
            // cair no resize (a direção é calculada no último
            // CursorMoved, antes do hover ser aplicado).
            resize-border-width: root.win-maximized
                || cap-min.hovered || cap-max.hovered || cap-close.hovered
                ? 0px : 6px;
            in-out property <image> win-icon;
            icon: root.win-icon;
            // Estado real da janela (backend sincroniza maximizado/
            // minimizado vindos do SO: snap, Win+seta, clique duplo).
            property <bool> win-maximized: root.maximized;
            default-font-family: "Segoe UI";
            preferred-width: 500px;
            preferred-height: 780px;
            min-width: 360px;
            min-height: 560px;
            // Navegação e preferências por aparelho (como no /app web).
            in-out property <int> tab: 0;
            in-out property <length> scroll-y: 0;
            in-out property <string> theme-choice: "system";
            in-out property <string> lang: "pt";
            in-out property <string> font-choice: "normal";
            // Reduzir movimento (SO/env, lido na abertura): barras
            // indeterminadas param e a largura não anima.
            in-out property <bool> reduce-motion: false;
            property <bool> dark: root.theme-choice == "dark"
                || (root.theme-choice != "light" && Palette.color-scheme == ColorScheme.dark);
            property <float> fs: root.font-choice == "small" ? 0.92
                : root.font-choice == "large" ? 1.14 : 1;
            property <color> paper: root.dark ? #171a1b : #f6f5f2;
            property <color> surface: root.dark ? #222627 : #ffffff;
            property <color> ink: root.dark ? #f4f1ea : #292929;
            property <color> ink-soft: root.dark ? #c3c9c6 : #5d5952;
            property <color> line: root.dark ? #485150 : #d9d5cf;
            property <color> accent: root.dark ? #b8d4d2 : #2a6b77;
            property <color> danger-ink: root.dark ? #cf9f9c : #942924;
            background: root.paper;
            animate background { duration: 240ms; easing: ease-out; }

            // Estado do servidor/supervisor.
            in-out property <string> status-kind: "starting";
            in-out property <string> status-text: "";
            in-out property <string> seal-text: "";
            in-out property <string> address: "";
            in-out property <bool> busy: false;
            in-out property <string> action-busy: "";
            in-out property <bool> api-error: false;
            in-out property <bool> confirm-restart: false;
            in-out property <bool> confirm-shutdown: false;
            property <bool> running: root.status-kind == "running";
            // Responsivo: rail lateral no largo, tab bar no estreito.
            in-out property <bool> wide: false;
            in-out property <bool> medium: false;
            in-out property <bool> compact: true;
            changed width => {
                root.wide = self.width >= 920px;
                root.medium = self.width >= 680px;
                root.compact = self.width < 560px;
            }
            in-out property <string> confirm-kind: "";
            in-out property <string> confirm-title: "";
            in-out property <string> confirm-body: "";
            in-out property <string> confirm-action: "";
            in-out property <string> pending-revoke-id: "";
            in-out property <string> pending-revoke-name: "";
            in-out property <string> toast-text: "";
            in-out property <string> cache-text: "—";
            in-out property <float> cache-frac: 0;
            in-out property <string> clients-text: "—";
            in-out property <string> storage-msg: "";
            property <bool> status-error: root.status-kind == "error"
                || root.status-kind == "handoff" || root.api-error;

            // Selos globais + Início.
            in-out property <string> air-text: "";
            in-out property <string> air-kind: "";
            in-out property <string> profile-name: "";
            in-out property <color> profile-color: #2a6b77;
            in-out property <string> week-title: "";
            in-out property <bool> week-loaded: false;
            in-out property <string> week-detail: "";
            in-out property <string> version: "—";
            in-out property <string> uptime: "—";
            in-out property <string> downloads: "—";
            in-out property <string> updated-text: "";

            // Reunião (controle nativo, Fase 2): espelho do /api/state.
            in-out property <bool> meet-loaded: false;
            in-out property <string> meet-overlay: "";
            in-out property <bool> meet-on-air: false;
            in-out property <string> meet-current: "";
            in-out property <string> meet-current-meta: "";
            in-out property <string> meet-next: "";
            in-out property <string> meet-next-meta: "";
            in-out property <string> meet-phase: "";
            in-out property <string> meet-progress: "";
            in-out property <float> meet-progress-frac: 0;
            in-out property <string> meet-selected: "";
            in-out property <bool> meet-has-selected: false;
            in-out property <bool> meet-can-next: false;
            in-out property <bool> meet-next-airs: false;
            in-out property <string> meet-timer: "--:--";
            in-out property <string> meet-timer-meta: "";
            in-out property <bool> meet-timer-running: false;
            in-out property <string> meet-msg: "";

            // Parear.
            in-out property <bool> lan-desired: false;
            in-out property <bool> mdns-desired: false;
            in-out property <bool> lan-bound: false;
            in-out property <string> lan-msg: "";
            in-out property <string> lan-btn: "";
            in-out property <string> mdns-btn: "";
            in-out property <string> pair-role: "view";
            in-out property <image> qr-image;
            in-out property <bool> has-qr: false;
            in-out property <bool> qr-expired: false;
            in-out property <string> pair-url: "";
            in-out property <string> pair-msg: "";
            in-out property <float> pair-expiry-frac: 1;
            in-out property <[DeviceItem]> devices;
            in-out property <bool> devices-empty: true;

            // Servidor.
            in-out property <string> update-msg: "";
            // Progresso do apply: frac 0..1 real (bytes/total do
            // servidor); -1 = indeterminado honesto (sem total ou
            // fase sem bytes: verificar/instalar/consultar).
            in-out property <bool> update-progress-visible: false;
            in-out property <float> update-progress-frac: -1;
            in-out property <string> update-progress-text: "";
            in-out property <bool> update-available: false;
            in-out property <string> update-channel: "stable";
            in-out property <string> autostart-msg: "";
            in-out property <string> autostart-btn: "";
            in-out property <string> autostart-hint: "";
            in-out property <bool> autostart-supported: false;
            in-out property <bool> autostart-on: false;
            in-out property <string> obs-msg: "";
            in-out property <bool> obs-enabled: false;
            in-out property <string> obs-host: "";
            in-out property <string> obs-port: "";
            in-out property <string> obs-password: "";
            in-out property <string> obs-password-placeholder: "";
            in-out property <string> obs-scene-cover: "";
            in-out property <string> obs-scene-part: "";
            in-out property <string> obs-scene-hidden: "";
            in-out property <bool> obs-dirty: false;
            in-out property <[SceneItem]> scenes;
            in-out property <string> scenes-msg: "";
            in-out property <bool> show-log: false;
            in-out property <[string]> log-lines;

            // Textos (dicionário PT/EN no Rust).
            in-out property <string> view-title: "Meeting Panel";
            in-out property <string> t-subtitle: "";
            in-out property <string> t-home: "";
            in-out property <string> t-meeting: "";
            in-out property <string> t-meet-live: "";
            in-out property <string> t-meet-current: "";
            in-out property <string> t-meet-next: "";
            in-out property <string> t-meet-empty: "";
            in-out property <string> t-meet-cover: "";
            in-out property <string> t-meet-hide: "";
            in-out property <string> t-meet-show-part: "";
            in-out property <string> t-meet-prepare-next: "";
            in-out property <string> t-meet-air-next: "";
            in-out property <string> t-meet-timer: "";
            in-out property <string> t-meet-start: "";
            in-out property <string> t-meet-pause: "";
            in-out property <string> t-meet-reset: "";
            in-out property <string> t-meet-note: "";
            in-out property <string> t-confirm-cover-title: "";
            in-out property <string> t-confirm-cover-body: "";
            in-out property <string> t-confirm-hide-title: "";
            in-out property <string> t-confirm-hide-body: "";
            in-out property <string> t-confirm-part-title: "";
            in-out property <string> t-confirm-part-body: "";
            in-out property <string> t-confirm-next-title: "";
            in-out property <string> t-confirm-next-body: "";
            in-out property <string> t-confirm-timer-title: "";
            in-out property <string> t-confirm-timer-body: "";
            in-out property <string> t-pair: "";
            in-out property <string> t-server: "";
            in-out property <string> t-server-card: "";
            in-out property <string> t-more: "";
            in-out property <string> t-week: "";
            in-out property <string> t-week-empty-hint: "";
            in-out property <string> t-pair-need-lan: "";
            in-out property <string> t-open-panel: "";
            in-out property <string> t-remote: "";
            in-out property <string> t-overlay: "";
            in-out property <string> t-version: "";
            in-out property <string> t-address: "";
            in-out property <string> t-uptime: "";
            in-out property <string> t-downloads: "";
            in-out property <string> t-retry: "";
            in-out property <string> t-pair-title: "";
            in-out property <string> t-pair-warn: "";
            in-out property <string> t-step1: "";
            in-out property <string> t-step2: "";
            in-out property <string> t-step3: "";
            in-out property <string> t-qr-placeholder: "";
            in-out property <string> t-qr-expired: "";
            in-out property <string> t-pair-hint: "";
            in-out property <string> t-pair-browser: "";
            in-out property <string> t-permission: "";
            in-out property <string> t-view: "";
            in-out property <string> t-operate: "";
            in-out property <string> t-generate: "";
            in-out property <string> t-copy: "";
            in-out property <string> t-devices-empty: "";
            in-out property <string> t-revoke: "";
            in-out property <string> t-update: "";
            in-out property <string> t-check-update: "";
            in-out property <string> t-apply-now: "";
            in-out property <string> t-channel: "";
            in-out property <string> t-channel-stable: "";
            in-out property <string> t-channel-dev: "";
            in-out property <string> t-channel-alpha: "";
            in-out property <string> t-channel-dev-warning: "";
            in-out property <string> t-channel-alpha-warning: "";
            in-out property <string> t-autostart: "";
            in-out property <string> t-obs: "";
            in-out property <string> t-obs-enable: "";
            in-out property <string> t-obs-host: "";
            in-out property <string> t-obs-port: "";
            in-out property <string> t-obs-password: "";
            in-out property <string> t-scene-cover: "";
            in-out property <string> t-scene-part: "";
            in-out property <string> t-scene-hidden: "";
            in-out property <string> t-obs-save: "";
            in-out property <string> t-obs-clear-password: "";
            in-out property <string> t-obs-note: "";
            in-out property <string> t-scenes: "";
            in-out property <string> t-assign-cover: "";
            in-out property <string> t-assign-part: "";
            in-out property <string> t-assign-hidden: "";
            in-out property <string> t-log: "";
            in-out property <string> t-log-empty: "";
            in-out property <string> t-restart: "";
            in-out property <string> t-restart-confirm: "";
            in-out property <string> t-start-server: "";
            in-out property <string> t-theme: "";
            in-out property <string> t-system: "";
            in-out property <string> t-light: "";
            in-out property <string> t-dark: "";
            in-out property <string> t-lang: "";
            in-out property <string> t-font: "";
            in-out property <string> t-font-small: "";
            in-out property <string> t-font-normal: "";
            in-out property <string> t-font-large: "";
            in-out property <string> t-appearance-note: "";
            in-out property <string> t-lang-note: "";
            in-out property <string> t-tray-note: "";
            in-out property <string> t-shutdown: "";
            in-out property <string> t-shutdown-title: "";
            in-out property <string> t-shutdown-body: "";
            in-out property <string> t-cancel: "";
            in-out property <string> t-about: "";
            in-out property <string> t-about-body: "";
            in-out property <string> t-licenses: "";
            in-out property <string> t-quit: "";
            in-out property <string> t-cache: "";
            in-out property <string> t-clients: "";
            in-out property <string> t-copy-address: "";
            in-out property <string> t-storage: "";
            in-out property <string> t-free-space: "";
            in-out property <string> t-backup-now: "";
            in-out property <string> t-copy-diag: "";
            in-out property <string> t-open-data: "";
            in-out property <string> t-open-logs: "";
            in-out property <string> t-test-obs: "";
            in-out property <string> t-refresh: "";
            in-out property <string> t-shortcuts: "";
            in-out property <string> t-confirm-restart-title: "";
            in-out property <string> t-confirm-restart-body: "";
            in-out property <string> t-confirm-revoke-title: "";
            in-out property <string> t-confirm-revoke-body: "";
            in-out property <string> t-confirm-prune-title: "";
            in-out property <string> t-confirm-prune-body: "";
            in-out property <string> t-confirm-update-title: "";
            in-out property <string> t-confirm-update-body: "";
            in-out property <string> t-confirm-password-title: "";
            in-out property <string> t-confirm-password-body: "";
            in-out property <string> t-confirm-quit-title: "";
            in-out property <string> t-confirm-quit-body: "";
            in-out property <string> t-confirm-alpha-title: "";
            in-out property <string> t-confirm-alpha-body: "";
            in-out property <string> t-use-alpha: "";
            in-out property <string> t-win-minimize: "";
            in-out property <string> t-win-maximize: "";
            in-out property <string> t-win-restore: "";
            in-out property <string> t-win-close: "";
            in-out property <string> t-win-close-tray: "";
            in-out property <string> t-tray-close-title: "";
            in-out property <string> t-tray-close-body: "";
            in-out property <string> t-tray-close-action: "";
            // Bandeja presente: fechar esconde (rótulo/tooltip dizem).
            in-out property <bool> win-has-tray: false;

            callback open-panel();
            callback open-remote();
            callback open-overlay();
            callback retry();
            callback tab-changed(int);
            callback lan-toggle();
            callback mdns-toggle();
            callback pair-new();
            callback copy-url();
            callback revoke(string);
            callback check-update();
            callback apply-update();
            callback channel-changed(string);
            callback autostart-toggle();
            callback obs-save();
            callback obs-clear-password();
            callback scene-assign(string, string);
            callback restart-server();
            callback shutdown-server();
            callback quit();
            callback theme-changed(string);
            callback lang-changed(string);
            callback font-changed(string);
            callback copy-address();
            callback open-data-folder();
            callback open-logs();
            callback backup-now();
            callback prune-cache();
            callback copy-diagnostics();
            callback refresh-now();
            callback test-obs();
            callback meet-cover();
            callback meet-hide();
            callback meet-show-part();
            callback meet-next-cue();
            callback meet-timer-cmd(string);
            callback win-minimize();
            callback win-toggle-maximize();
            callback win-close();
            callback win-close-confirmed();

            VerticalLayout {
                // Barra de título transparente integrada ao papel do
                // app: logo B + nome à esquerda (área de arrastar,
                // clique duplo maximiza/restaura), captions à direita
                // rentes ao canto. Sem linha divisória: é a mesma
                // superfície do hero logo abaixo. Sem foco da janela,
                // logo/nome/captions esmaecem juntos.
                Rectangle {
                    height: 40px;
                    vertical-stretch: 0;
                    background: root.paper;
                    animate background { duration: 240ms; easing: ease-out; }
                    HorizontalLayout {
                        WindowMoveArea {
                            horizontal-stretch: 1;
                            // Clique simples não move (filhos seguem
                            // clicáveis); duplo alterna maximizado,
                            // como na barra do sistema.
                            TouchArea {
                                double-clicked => { root.win-toggle-maximize(); }
                            }
                            HorizontalLayout {
                                padding-left: 12px;
                                spacing: 9px;
                                alignment: start;
                                VerticalLayout {
                                    alignment: center;
                                    LogoB {
                                        size: 20px;
                                        dark: root.dark;
                                        opacity: WinActivity.active ? 1 : 0.5;
                                        animate opacity { duration: 150ms; easing: ease-out; }
                                    }
                                }
                                VerticalLayout {
                                    alignment: center;
                                    Text {
                                        text: "Meeting Panel";
                                        font-size: 14px * root.fs;
                                        font-weight: 650;
                                        color: root.ink.with-alpha(
                                            WinActivity.active ? 1 : 0.5);
                                        animate color { duration: 150ms; easing: ease-out; }
                                        overflow: elide;
                                        accessible-role: AccessibleRole.text;
                                        accessible-label: "Meeting Panel";
                                    }
                                }
                            }
                        }
                        cap-min := CaptionButton {
                            tip-right: 92px;
                            glyph: "M5 12h14";
                            label: root.t-win-minimize;
                            dark: root.dark;
                            clicked => { root.win-minimize(); }
                        }
                        cap-max := CaptionButton {
                            tip-right: 46px;
                            glyph: root.win-maximized
                                ? "M8.5 8.5h10v10h-10z M5.5 15.5v-10h10"
                                : "M6 6h12v12H6z";
                            label: root.win-maximized
                                ? root.t-win-restore : root.t-win-maximize;
                            dark: root.dark;
                            clicked => { root.win-toggle-maximize(); }
                        }
                        cap-close := CaptionButton {
                            glyph: "M6 6l12 12M18 6L6 18";
                            label: root.win-has-tray
                                ? root.t-win-close-tray : root.t-win-close;
                            dark: root.dark;
                            close: true;
                            clicked => { root.win-close(); }
                        }
                    }
                }
                // Hero como o do /app: título da tela + selos (a marca
                // já está na barra de título, sem duplicar). A área de
                // arrastar da barra se estende ao hero inteiro: fora
                // dos controles (selos/textos não consomem o mouse) dá
                // para arrastar e dar clique duplo; o botão Repetir,
                // por cima, segue clicável.
                Rectangle {
                    // Altura presa ao conteúdo (bloco 19): sem isto,
                    // ao reiniciar o servidor o conteúdo encolhe
                    // (meet-loaded=false etc.) e a distribuição de
                    // sobra do VerticalLayout esticava o hero até
                    // metade da janela. Teto p/ status longo (erro/
                    // handoff) não empurrar a tela; clip corta o
                    // excedente em vez de crescer. Teto escala com
                    // a fonte (260 * fs): fonte grande não corta.
                    vertical-stretch: 0;
                    height: min(hero-content.preferred-height, 260px * root.fs);
                    clip: true;
                    background: root.paper;
                    animate background { duration: 240ms; easing: ease-out; }
                    WindowMoveArea {
                        TouchArea {
                            double-clicked => { root.win-toggle-maximize(); }
                        }
                    }
                    hero-content := VerticalLayout {
                        padding-left: 14px;
                        padding-right: 14px;
                        padding-top: 2px;
                        padding-bottom: 10px;
                        spacing: 8px;
                        HorizontalLayout {
                            spacing: 10px;
                            VerticalLayout {
                                alignment: center;
                                spacing: 2px;
                                min-width: 0px;
                                Text {
                                    text: root.view-title;
                                    font-size: 17px * root.fs;
                                    font-weight: 700;
                                    color: root.ink;
                                    overflow: elide;
                                    accessible-role: AccessibleRole.text;
                                    accessible-label: root.view-title;
                                }
                                Text {
                                    text: root.t-subtitle;
                                    font-size: 12px * root.fs;
                                    color: root.ink-soft;
                                    overflow: elide;
                                }
                            }
                            Rectangle { horizontal-stretch: 1; }
                            if root.updated-text != "": VerticalLayout {
                                alignment: center;
                                Text {
                                    text: root.updated-text;
                                    font-size: 12px * root.fs;
                                    color: root.ink-soft;
                                    overflow: elide;
                                }
                            }
                        }
                        HorizontalLayout {
                            spacing: 6px;
                            alignment: start;
                            Seal {
                                text: root.seal-text;
                                dark: root.dark;
                                fs: root.fs;
                                dot: root.status-error ? #942924
                                    : root.running ? (root.dark ? #7fc79b : #2e7d4f) : #ab7800;
                            }
                            if root.air-kind != "": Seal {
                                text: root.air-text;
                                dark: root.dark;
                                fs: root.fs;
                                show-dot: false;
                                filled: root.air-kind == "onair";
                                gold: root.air-kind == "rehearsal";
                            }
                            if root.profile-name != "": Seal {
                                text: root.profile-name;
                                dark: root.dark;
                                fs: root.fs;
                                dot: root.profile-color;
                            }
                            if root.status-error || root.status-kind == "stopped": KitButton {
                                horizontal-stretch: 0;
                                text: root.t-retry;
                                dark: root.dark;
                                fs: root.fs;
                                small: true;
                                enabled: !root.busy;
                                clicked => { root.retry(); }
                            }
                        }
                        if root.status-text != "": Text {
                            text: root.status-text;
                            font-size: 13px * root.fs;
                            font-weight: root.status-error ? 650 : 500;
                            color: root.status-error ? root.danger-ink : root.ink-soft;
                            wrap: word-wrap;
                            accessible-role: AccessibleRole.text;
                            accessible-label: root.status-text;
                            accessible-live-region: polite;
                        }
                        if root.busy: Rectangle {
                            height: 3px;
                            border-radius: 2px;
                            clip: true;
                            background: root.dark ? #263e40 : #e7f0f1;
                            accessible-role: progress-indicator;
                            accessible-label: root.status-text;
                            // Indeterminado de verdade (antes era uma
                            // barra parada em 40%, cara de travado
                            // justamente no restart).
                            property <float> phase: 0;
                            Timer {
                                interval: 16ms;
                                running: root.busy && !root.reduce-motion;
                                triggered => {
                                    parent.phase = parent.phase >= 1.4
                                        ? 0 : parent.phase + 0.02;
                                }
                            }
                            Rectangle {
                                x: parent.width * ((root.reduce-motion ? 0.7 : parent.phase) - 0.4);
                                width: parent.width * 0.4;
                                height: 3px;
                                border-radius: 2px;
                                background: root.dark ? #8fc1c4 : #2a6b77;
                            }
                        }
                    }
                    Rectangle {
                        y: parent.height - 1px;
                        height: 1px;
                        background: root.line;
                    }
                }

                HorizontalLayout {
                    vertical-stretch: 1;
                    if root.wide: Rectangle {
                        width: 216px;
                        background: root.surface;
                        animate background { duration: 240ms; easing: ease-out; }
                        Rectangle { x: parent.width - 1px; width: 1px; height: parent.height; background: root.line; }
                        VerticalLayout {
                            padding: 12px;
                            spacing: 6px;
                            accessible-role: tab-list;
                            TabButton { text: root.t-home; icon: "M4 11l8-7 8 7v9a1 1 0 0 1-1 1h-5v-6h-4v6H5a1 1 0 0 1-1-1z"; dark: root.dark; fs: root.fs; selected: root.tab == 0; clicked => { root.tab = 0; root.scroll-y = 0; root.tab-changed(0); } }
                            TabButton { text: root.t-meeting; icon: "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18 M12 7v5l3 2"; dark: root.dark; fs: root.fs; selected: root.tab == 1; clicked => { root.tab = 1; root.scroll-y = 0; root.tab-changed(1); } }
                            TabButton { text: root.t-pair; icon: "M7 2.5h10v19H7z M11 18.5h2"; dark: root.dark; fs: root.fs; selected: root.tab == 2; clicked => { root.tab = 2; root.scroll-y = 0; root.tab-changed(2); } }
                            TabButton { text: root.t-server; icon: "M3 4h18v7H3z M3 13h18v7H3z M7 7.5h.01 M7 16.5h.01"; dark: root.dark; fs: root.fs; selected: root.tab == 3; clicked => { root.tab = 3; root.scroll-y = 0; root.tab-changed(3); } }
                            TabButton { text: root.t-more; icon: "M5 12a1.7 1.7 0 1 0 .01 0 M12 12a1.7 1.7 0 1 0 .01 0 M19 12a1.7 1.7 0 1 0 .01 0"; dark: root.dark; fs: root.fs; selected: root.tab == 4; clicked => { root.tab = 4; root.scroll-y = 0; root.tab-changed(4); } }
                            Rectangle { vertical-stretch: 1; }
                            Msg { text: root.t-shortcuts; dark: root.dark; fs: root.fs; }
                        }
                    }
                Rectangle {
                    horizontal-stretch: 1;
                    KitScroll {
                        dark: root.dark;
                        max-content: root.wide ? 1020px : root.medium ? 760px : 10000px;
                        bottom-pad: root.wide ? 24px : 96px;
                        content-y <=> root.scroll-y;

                        // ---------- Início ----------
                        if root.tab == 0: VerticalLayout {
                            spacing: 12px;
                            alignment: start;
                            Card {
                                title: root.t-week;
                                icon: "M3 5h18v16H3z M3 10h18 M8 3v4 M16 3v4";
                                dark: root.dark;
                                fs: root.fs;
                                Text {
                                    text: root.week-title;
                                    font-size: 18px * root.fs;
                                    font-weight: 700;
                                    color: root.ink;
                                    wrap: word-wrap;
                                    accessible-role: AccessibleRole.text;
                                    accessible-label: root.week-title;
                                }
                                if root.week-detail != "": Msg {
                                    text: root.week-detail;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                if root.running && !root.week-loaded: Msg {
                                    text: root.t-week-empty-hint;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                KitButton {
                                    text: root.t-open-panel;
                                    icon: "M3 4h18v13H3z M12 17v3 M8.5 20.5h7";
                                    primary: true;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && !root.busy;
                                    clicked => { root.open-panel(); }
                                }
                                if root.compact: VerticalLayout {
                                    spacing: 8px;
                                    KitButton { text: root.t-remote; icon: "M7 2.5h10v19H7z M11 18.5h2"; dark: root.dark; fs: root.fs; enabled: root.running && !root.busy; clicked => { root.open-remote(); } }
                                    KitButton { text: root.t-overlay; icon: "M10 8l6 4-6 4z M3 5h18v14H3z"; dark: root.dark; fs: root.fs; enabled: root.running && !root.busy; clicked => { root.open-overlay(); } }
                                }
                                if !root.compact: HorizontalLayout {
                                    spacing: 8px;
                                    KitButton {
                                        text: root.t-remote;
                                        icon: "M7 2.5h10v19H7z M11 18.5h2";
                                        dark: root.dark;
                                        fs: root.fs;
                                        enabled: root.running && !root.busy;
                                        clicked => { root.open-remote(); }
                                    }
                                    KitButton {
                                        text: root.t-overlay;
                                        icon: "M10 8l6 4-6 4z M3 5h18v14H3z";
                                        dark: root.dark;
                                        fs: root.fs;
                                        enabled: root.running && !root.busy;
                                        clicked => { root.open-overlay(); }
                                    }
                                }
                            }
                            Card {
                                title: root.t-server-card;
                                icon: "M3 4h18v7H3z M3 13h18v7H3z M7 7.5h.01 M7 16.5h.01";
                                dark: root.dark;
                                fs: root.fs;
                                HorizontalLayout {
                                    spacing: 14px;
                                    VerticalLayout {
                                        spacing: 2px;
                                        Text { text: root.t-version; font-size: 12px * root.fs; font-weight: 600; color: root.ink-soft; }
                                        Text { text: root.version; font-size: 14.5px * root.fs; font-weight: 650; color: root.ink; accessible-role: AccessibleRole.text; accessible-label: root.t-version + ": " + root.version; }
                                    }
                                    VerticalLayout {
                                        spacing: 2px;
                                        Text { text: root.t-address; font-size: 12px * root.fs; font-weight: 600; color: root.ink-soft; }
                                        Text { text: root.address; font-size: 14.5px * root.fs; font-weight: 650; color: root.ink; accessible-role: AccessibleRole.text; accessible-label: root.t-address + ": " + root.address; }
                                    }
                                }
                                HorizontalLayout {
                                    spacing: 14px;
                                    VerticalLayout {
                                        spacing: 2px;
                                        Text { text: root.t-uptime; font-size: 12px * root.fs; font-weight: 600; color: root.ink-soft; }
                                        Text { text: root.uptime; font-size: 14.5px * root.fs; font-weight: 650; color: root.ink; accessible-role: AccessibleRole.text; accessible-label: root.t-uptime + ": " + root.uptime; }
                                    }
                                    VerticalLayout {
                                        spacing: 2px;
                                        Text { text: root.t-downloads; font-size: 12px * root.fs; font-weight: 600; color: root.ink-soft; }
                                        Text { text: root.downloads; font-size: 14.5px * root.fs; font-weight: 650; color: root.ink; wrap: word-wrap; accessible-role: AccessibleRole.text; accessible-label: root.t-downloads + ": " + root.downloads; }
                                    }
                                }
                                HorizontalLayout {
                                    spacing: 14px;
                                    VerticalLayout {
                                        spacing: 4px;
                                        Text { text: root.t-cache; font-size: 12px * root.fs; font-weight: 600; color: root.ink-soft; }
                                        Text { text: root.cache-text; font-size: 14.5px * root.fs; font-weight: 650; color: root.ink; accessible-role: AccessibleRole.text; accessible-label: root.t-cache + ": " + root.cache-text; }
                                        Rectangle {
                                            height: 6px; border-radius: 3px;
                                            background: root.dark ? #263e40 : #e7f0f1;
                                            accessible-role: progress-indicator;
                                            accessible-label: root.t-cache + ": " + root.cache-text;
                                            Rectangle { x: 0px; width: parent.width * min(1, max(0, root.cache-frac)); height: 6px; border-radius: 3px; background: root.cache-frac > 0.9 ? #942924 : #2a6b77; animate width { duration: 240ms; easing: ease-out; } }
                                        }
                                    }
                                    VerticalLayout {
                                        spacing: 2px;
                                        Text { text: root.t-clients; font-size: 12px * root.fs; font-weight: 600; color: root.ink-soft; }
                                        Text { text: root.clients-text; font-size: 14.5px * root.fs; font-weight: 650; color: root.ink; wrap: word-wrap; accessible-role: AccessibleRole.text; accessible-label: root.t-clients + ": " + root.clients-text; }
                                    }
                                }
                                HorizontalLayout {
                                    spacing: 8px;
                                    KitButton { text: root.t-copy-address; small: true; dark: root.dark; fs: root.fs; enabled: root.running; clicked => { root.copy-address(); } }
                                    KitButton { text: root.t-refresh; small: true; dark: root.dark; fs: root.fs; enabled: !root.busy; clicked => { root.refresh-now(); } }
                                }
                            }
                        }

                        // ---------- Reunião (controle nativo) ----------
                        if root.tab == 1: VerticalLayout {
                            spacing: 12px;
                            alignment: start;
                            Card {
                                title: root.t-meet-live;
                                icon: "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18 M12 7v5l3 2";
                                tone: root.meet-on-air ? 2 : 0;
                                dark: root.dark;
                                fs: root.fs;
                                if !root.meet-loaded: Msg {
                                    text: root.t-meet-empty;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                if root.meet-loaded: VerticalLayout {
                                    spacing: 8px;
                                    HorizontalLayout {
                                        spacing: 6px;
                                        alignment: start;
                                        Seal {
                                            text: root.meet-overlay;
                                            dark: root.dark;
                                            fs: root.fs;
                                            show-dot: false;
                                            filled: root.meet-on-air;
                                        }
                                        if root.meet-phase != "": Seal {
                                            text: root.meet-phase;
                                            dark: root.dark;
                                            fs: root.fs;
                                            show-dot: false;
                                        }
                                    }
                                    Text {
                                        text: root.t-meet-current;
                                        font-size: 12px * root.fs;
                                        font-weight: 600;
                                        color: root.ink-soft;
                                    }
                                    Text {
                                        text: root.meet-current;
                                        font-size: 19px * root.fs;
                                        font-weight: 700;
                                        color: root.ink;
                                        wrap: word-wrap;
                                        accessible-role: AccessibleRole.text;
                                        accessible-label: root.t-meet-current + ": " + root.meet-current;
                                        accessible-live-region: polite;
                                    }
                                    if root.meet-current-meta != "": Msg {
                                        text: root.meet-current-meta;
                                        dark: root.dark;
                                        fs: root.fs;
                                    }
                                    if root.meet-progress != "": VerticalLayout {
                                        spacing: 4px;
                                        Rectangle {
                                            height: 6px; border-radius: 3px;
                                            background: root.dark ? #263e40 : #e7f0f1;
                                            accessible-role: progress-indicator;
                                            accessible-label: root.meet-progress;
                                            Rectangle { x: 0px; width: parent.width * min(1, max(0, root.meet-progress-frac)); height: 6px; border-radius: 3px; background: #2a6b77; animate width { duration: 240ms; easing: ease-out; } }
                                        }
                                        Msg { text: root.meet-progress; dark: root.dark; fs: root.fs; }
                                    }
                                    Text {
                                        text: root.t-meet-next;
                                        font-size: 12px * root.fs;
                                        font-weight: 600;
                                        color: root.ink-soft;
                                    }
                                    Text {
                                        text: root.meet-next;
                                        font-size: 15px * root.fs;
                                        font-weight: 650;
                                        color: root.ink;
                                        wrap: word-wrap;
                                        accessible-role: AccessibleRole.text;
                                        accessible-label: root.t-meet-next + ": " + root.meet-next;
                                    }
                                    if root.meet-next-meta != "": Msg {
                                        text: root.meet-next-meta;
                                        dark: root.dark;
                                        fs: root.fs;
                                    }
                                }
                                if root.meet-msg != "": Text {
                                    text: root.meet-msg;
                                    font-size: 13.5px * root.fs;
                                    font-weight: 600;
                                    color: root.danger-ink;
                                    wrap: word-wrap;
                                    accessible-role: AccessibleRole.text;
                                    accessible-label: root.meet-msg;
                                    accessible-live-region: polite;
                                }
                            }
                            Card {
                                title: root.t-meeting;
                                icon: "M10 8l6 4-6 4z M3 5h18v14H3z";
                                dark: root.dark;
                                fs: root.fs;
                                KitButton {
                                    text: root.t-meet-show-part + (root.meet-selected != "" ? ": " + root.meet-selected : "");
                                    label: root.t-meet-show-part + ": " + root.meet-selected;
                                    primary: true;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && root.meet-loaded && root.meet-has-selected && root.action-busy != "meeting";
                                    clicked => { root.confirm-kind = "part"; }
                                }
                                KitButton {
                                    text: root.meet-next-airs ? root.t-meet-air-next : root.t-meet-prepare-next;
                                    icon: "M5 4l9 8-9 8z M18 4v16";
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && root.meet-loaded && root.meet-can-next && root.action-busy != "meeting";
                                    clicked => {
                                        if (root.meet-next-airs) { root.confirm-kind = "next"; }
                                        else { root.meet-next-cue(); }
                                    }
                                }
                                if root.compact: VerticalLayout {
                                    spacing: 8px;
                                    KitButton { text: root.t-meet-cover; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy != "meeting"; clicked => { root.confirm-kind = "cover"; } }
                                    KitButton { text: root.t-meet-hide; danger: true; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy != "meeting"; clicked => { root.confirm-kind = "hide"; } }
                                }
                                if !root.compact: HorizontalLayout {
                                    spacing: 8px;
                                    KitButton { text: root.t-meet-cover; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy != "meeting"; clicked => { root.confirm-kind = "cover"; } }
                                    KitButton { text: root.t-meet-hide; danger: true; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy != "meeting"; clicked => { root.confirm-kind = "hide"; } }
                                }
                                Msg { text: root.t-meet-note; dark: root.dark; fs: root.fs; }
                            }
                            Card {
                                title: root.t-meet-timer;
                                icon: "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18 M12 7v5l3 2";
                                tone: 1;
                                dark: root.dark;
                                fs: root.fs;
                                Text {
                                    text: root.meet-timer;
                                    font-size: 40px * root.fs;
                                    font-weight: 750;
                                    color: root.ink;
                                    horizontal-alignment: center;
                                    accessible-role: AccessibleRole.text;
                                    accessible-label: root.t-meet-timer + ": " + root.meet-timer + (root.meet-timer-meta != "" ? " · " + root.meet-timer-meta : "");
                                }
                                if root.meet-timer-meta != "": Text {
                                    text: root.meet-timer-meta;
                                    font-size: 13px * root.fs;
                                    color: root.ink-soft;
                                    horizontal-alignment: center;
                                }
                                HorizontalLayout {
                                    spacing: 8px;
                                    alignment: center;
                                    KitButton {
                                        text: root.meet-timer-running ? root.t-meet-pause : root.t-meet-start;
                                        primary: !root.meet-timer-running;
                                        dark: root.dark;
                                        fs: root.fs;
                                        enabled: root.running && root.action-busy != "meeting";
                                        clicked => { root.meet-timer-cmd(root.meet-timer-running ? "pause" : "start"); }
                                    }
                                    KitButton { text: "−1 min"; small: true; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy != "meeting"; clicked => { root.meet-timer-cmd("adjust:-60"); } }
                                    KitButton { text: "+1 min"; small: true; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy != "meeting"; clicked => { root.meet-timer-cmd("adjust:60"); } }
                                    KitButton { text: root.t-meet-reset; small: true; danger: true; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy != "meeting"; clicked => { root.confirm-kind = "timer-reset"; } }
                                }
                            }
                        }

                        // ---------- Parear ----------
                        if root.tab == 2: VerticalLayout {
                            spacing: 12px;
                            alignment: start;
                            Card {
                                title: root.t-pair-title;
                                icon: "M7 2.5h10v19H7z M11 18.5h2";
                                dark: root.dark;
                                fs: root.fs;
                                Rectangle {
                                    border-radius: 8px;
                                    border-width: 1px;
                                    border-color: root.dark ? #7a4a45 : #d8aca6;
                                    background: root.dark ? #452827 : #f7e7e5;
                                    HorizontalLayout {
                                        padding: 12px;
                                        spacing: 10px;
                                        VerticalLayout {
                                            alignment: start;
                                            Icon {
                                                d: "M12 3L2.5 20h19z M12 10v4.5 M12 17.5h.01";
                                                size: 18px;
                                                tint: root.danger-ink;
                                            }
                                        }
                                        Text {
                                            text: root.t-pair-warn;
                                            font-size: 13.5px * root.fs;
                                            color: root.ink;
                                            wrap: word-wrap;
                                            accessible-role: AccessibleRole.text;
                                            accessible-label: root.t-pair-warn;
                                        }
                                    }
                                }
                                HorizontalLayout {
                                    alignment: center;
                                    VerticalLayout {
                                        spacing: 8px;
                                        Rectangle {
                                            width: 196px;
                                            height: 196px;
                                            border-radius: 8px;
                                            border-width: 1px;
                                            border-color: root.line;
                                            background: #ffffff;
                                            accessible-role: image;
                                            accessible-label: root.has-qr ? root.t-step3 : root.t-qr-placeholder;
                                            if root.has-qr: Image {
                                                width: parent.width;
                                                height: parent.height;
                                                source: root.qr-image;
                                                image-rendering: pixelated;
                                                accessible-role: none;
                                            }
                                            if !root.has-qr: Text {
                                                width: parent.width - 24px;
                                                x: 12px;
                                                height: parent.height;
                                                text: root.qr-expired ? root.t-qr-expired : root.t-qr-placeholder;
                                                font-size: 13px * root.fs;
                                                color: #66625d;
                                                horizontal-alignment: center;
                                                vertical-alignment: center;
                                                wrap: word-wrap;
                                            }
                                        }
                                        if root.has-qr: Rectangle {
                                            width: 196px;
                                            height: 5px;
                                            border-radius: 3px;
                                            background: root.dark ? #263e40 : #e7f0f1;
                                            accessible-role: progress-indicator;
                                            accessible-label: root.pair-msg;
                                            Rectangle {
                                                width: parent.width * root.pair-expiry-frac;
                                                height: 5px;
                                                border-radius: 3px;
                                                background: #2a6b77;
                                                animate width { duration: 900ms; easing: linear; }
                                            }
                                        }
                                    }
                                }
                                Text {
                                    text: root.t-permission;
                                    font-size: 13px * root.fs;
                                    font-weight: 650;
                                    color: root.ink-soft;
                                }
                                SegTrack {
                                    dark: root.dark;
                                    accessible-label: root.t-permission;
                                    SegButton {
                                        text: root.t-view;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.pair-role == "view";
                                        clicked => { root.pair-role = "view"; }
                                    }
                                    SegButton {
                                        text: root.t-operate;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.pair-role == "operate";
                                        clicked => { root.pair-role = "operate"; }
                                    }
                                }
                                KitButton {
                                    text: root.t-generate;
                                    primary: true;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && root.lan-bound && root.action-busy == "";
                                    clicked => { root.pair-new(); }
                                }
                                if !root.lan-bound: Msg {
                                    text: root.t-pair-need-lan;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                if root.pair-msg != "": Msg {
                                    text: root.pair-msg;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                if root.pair-url != "": Text {
                                    text: root.t-pair-browser;
                                    font-size: 13px * root.fs;
                                    font-weight: 650;
                                    color: root.ink-soft;
                                    accessible-role: AccessibleRole.text;
                                    accessible-label: root.t-pair-browser;
                                }
                                if root.pair-url != "": Text {
                                    text: root.pair-url;
                                    font-size: 12px * root.fs;
                                    color: root.ink-soft;
                                    wrap: word-wrap;
                                    accessible-role: AccessibleRole.text;
                                    accessible-label: root.pair-url;
                                }
                                if root.pair-url != "": KitButton {
                                    text: root.t-copy;
                                    dark: root.dark;
                                    fs: root.fs;
                                    small: true;
                                    enabled: root.running && root.has-qr && root.pair-url != "";
                                    clicked => { root.copy-url(); }
                                }
                                StepRow { n: "1"; text: root.t-step1; done: root.lan-bound && root.lan-desired; dark: root.dark; fs: root.fs; }
                                StepRow { n: "2"; text: root.t-step2; done: root.lan-bound && root.lan-desired && (root.has-qr || !root.devices-empty); dark: root.dark; fs: root.fs; }
                                StepRow { n: "3"; text: root.t-step3; done: root.lan-bound && root.lan-desired && !root.devices-empty; dark: root.dark; fs: root.fs; }
                                Msg { text: root.t-pair-hint; dark: root.dark; fs: root.fs; }
                                if root.lan-msg != "": Msg {
                                    text: root.lan-msg;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                HorizontalLayout {
                                    spacing: 8px;
                                    KitButton {
                                        text: root.lan-btn;
                                        dark: root.dark;
                                        fs: root.fs;
                                        small: true;
                                        checkable: true;
                                        toggle-on: root.lan-desired;
                                        enabled: root.running && root.action-busy == "";
                                        clicked => { root.lan-toggle(); }
                                    }
                                    KitButton {
                                        text: root.mdns-btn;
                                        dark: root.dark;
                                        fs: root.fs;
                                        small: true;
                                        checkable: true;
                                        toggle-on: root.mdns-desired;
                                        enabled: root.running && root.action-busy == "";
                                        clicked => { root.mdns-toggle(); }
                                    }
                                }
                                if root.devices-empty: Msg {
                                    text: root.t-devices-empty;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                VerticalLayout {
                                    spacing: 8px;
                                    accessible-role: list;
                                    accessible-label: root.t-pair-title;
                                    for device in root.devices: Rectangle {
                                        border-radius: 4px;
                                        border-width: 1px;
                                        border-color: root.line;
                                        background: root.dark ? #2b3030 : #fbfaf8;
                                        accessible-role: list-item;
                                        accessible-label: device.name + ", " + device.badge + ", " + device.meta;
                                        HorizontalLayout {
                                            padding: 10px;
                                            spacing: 10px;
                                            Rectangle {
                                                width: 32px;
                                                height: 32px;
                                                border-radius: 4px;
                                                border-width: 1px;
                                                border-color: root.line;
                                                background: root.surface;
                                                Icon {
                                                    x: 7px;
                                                    y: 7px;
                                                    size: 18px;
                                                    d: "M7 2.5h10v19H7z M11 18.5h2";
                                                    tint: root.accent;
                                                }
                                            }
                                            VerticalLayout {
                                                alignment: center;
                                                spacing: 2px;
                                                HorizontalLayout {
                                                    spacing: 8px;
                                                    alignment: start;
                                                    Text {
                                                        text: device.name;
                                                        font-size: 14.5px * root.fs;
                                                        font-weight: 650;
                                                        color: root.ink;
                                                        overflow: elide;
                                                    }
                                                    Rectangle {
                                                        height: 20px;
                                                        border-radius: 10px;
                                                        background: root.dark ? #263e40 : #e7f0f1;
                                                        HorizontalLayout {
                                                            padding-left: 8px;
                                                            padding-right: 8px;
                                                            Text {
                                                                text: device.badge;
                                                                font-size: 11px * root.fs;
                                                                font-weight: 800;
                                                                color: root.accent;
                                                                vertical-alignment: center;
                                                            }
                                                        }
                                                    }
                                                }
                                                if device.meta != "": Text {
                                                    text: device.meta;
                                                    font-size: 12px * root.fs;
                                                    color: root.ink-soft;
                                                    wrap: word-wrap;
                                                }
                                            }
                                            KitButton {
                                                text: root.t-revoke;
                                                label: root.t-revoke + ": " + device.name;
                                                danger: true;
                                                dark: root.dark;
                                                fs: root.fs;
                                                small: true;
                                                enabled: root.running && root.action-busy != "revoke:" + device.id;
                                                clicked => { root.pending-revoke-id = device.id; root.pending-revoke-name = device.name; root.confirm-kind = "revoke"; }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // ---------- Servidor ----------
                        if root.tab == 3: VerticalLayout {
                            spacing: 12px;
                            alignment: start;
                            Card {
                                title: root.t-update;
                                icon: "M12 3v11 M8 10l4 4 4-4 M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2";
                                tone: 1;
                                dark: root.dark;
                                fs: root.fs;
                                Text {
                                    text: root.t-channel;
                                    font-size: 13px * root.fs;
                                    font-weight: 650;
                                    color: root.ink-soft;
                                }
                                SegTrack {
                                    dark: root.dark;
                                    accessible-label: root.t-channel;
                                    SegButton {
                                        text: root.t-channel-stable;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.update-channel == "stable";
                                        enabled: root.running && root.action-busy == "";
                                        clicked => {
                                            if (root.update-channel != "stable") {
                                                root.channel-changed("stable");
                                            }
                                        }
                                    }
                                    SegButton {
                                        text: root.t-channel-dev;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.update-channel == "dev";
                                        enabled: root.running && root.action-busy == "";
                                        clicked => {
                                            if (root.update-channel != "dev") {
                                                root.channel-changed("dev");
                                            }
                                        }
                                    }
                                    SegButton {
                                        text: root.t-channel-alpha;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.update-channel == "alpha";
                                        enabled: root.running && root.action-busy == "";
                                        clicked => {
                                            // Alpha só após confirmar (padrão
                                            // do painel); cancelar mantém o
                                            // canal atual selecionado.
                                            if (root.update-channel != "alpha") {
                                                root.confirm-kind = "alpha";
                                            }
                                        }
                                    }
                                }
                                if root.update-channel == "dev": Msg {
                                    text: root.t-channel-dev-warning;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                if root.update-channel == "alpha": Msg {
                                    text: root.t-channel-alpha-warning;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                HorizontalLayout {
                                    spacing: 8px;
                                    KitButton {
                                        text: root.t-check-update;
                                        dark: root.dark;
                                        fs: root.fs;
                                        enabled: root.running && root.action-busy == "";
                                        clicked => { root.check-update(); }
                                    }
                                    if root.update-available: KitButton {
                                        text: root.t-apply-now;
                                        primary: true;
                                        dark: root.dark;
                                        fs: root.fs;
                                        enabled: root.running && root.action-busy == "";
                                        clicked => { root.confirm-kind = "update"; }
                                    }
                                }
                                if root.update-msg != "": Msg {
                                    text: root.update-msg;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                if root.update-progress-visible: VerticalLayout {
                                    spacing: 4px;
                                    Rectangle {
                                        height: 6px; border-radius: 3px;
                                        clip: true;
                                        background: root.dark ? #263e40 : #e7f0f1;
                                        accessible-role: progress-indicator;
                                        accessible-label: root.update-progress-text != "" ? root.update-progress-text : root.update-msg;
                                        accessible-value: root.update-progress-frac >= 0 ? root.update-progress-frac : "";
                                        accessible-value-minimum: 0.0;
                                        accessible-value-maximum: 1.0;
                                        if root.update-progress-frac >= 0: Rectangle {
                                            x: 0px;
                                            width: parent.width * min(1, max(0, root.update-progress-frac));
                                            height: 6px; border-radius: 3px;
                                            background: root.dark ? #8fc1c4 : #2a6b77;
                                            animate width { duration: root.reduce-motion ? 0ms : 240ms; easing: ease-out; }
                                        }
                                        if root.update-progress-frac < 0: Rectangle {
                                            // Indeterminado de verdade, mesmo
                                            // padrão da barra de status.
                                            property <float> phase: 0;
                                            Timer {
                                                interval: 16ms;
                                                running: root.update-progress-visible && root.update-progress-frac < 0 && !root.reduce-motion;
                                                triggered => {
                                                    parent.phase = parent.phase >= 1.4
                                                        ? 0 : parent.phase + 0.02;
                                                }
                                            }
                                            x: parent.width * ((root.reduce-motion ? 0.7 : self.phase) - 0.4);
                                            width: parent.width * 0.4;
                                            height: 6px; border-radius: 3px;
                                            background: root.dark ? #8fc1c4 : #2a6b77;
                                        }
                                    }
                                    if root.update-progress-text != "": Msg {
                                        text: root.update-progress-text;
                                        dark: root.dark;
                                        fs: root.fs;
                                    }
                                }
                                KitButton {
                                    // Confirmação em 2 toques: reiniciar no meio
                                    // da reunião derruba painel/overlay.
                                    text: root.status-kind == "stopped" || root.status-kind == "error"
                                        ? root.t-start-server : root.t-restart;
                                    icon: "M20 12a8 8 0 1 1-2.3-5.6 M20 3v5h-5";
                                    danger: true;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: !root.busy && root.status-kind != "handoff";
                                    clicked => {
                                        if (root.status-kind == "stopped" || root.status-kind == "error") {
                                            root.restart-server();
                                        } else {
                                            root.confirm-kind = "restart";
                                        }
                                    }
                                }
                            }
                            Card {
                                title: root.t-autostart;
                                icon: "M12 3v8 M6.3 6.5a8 8 0 1 0 11.4 0";
                                dark: root.dark;
                                fs: root.fs;
                                if root.autostart-msg != "": Msg {
                                    text: root.autostart-msg;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                KitButton {
                                    text: root.autostart-btn;
                                    dark: root.dark;
                                    fs: root.fs;
                                    checkable: true;
                                    toggle-on: root.autostart-on;
                                    enabled: root.running && root.autostart-supported && root.action-busy == "";
                                    clicked => { root.autostart-toggle(); }
                                }
                                Msg { text: root.autostart-hint; dark: root.dark; fs: root.fs; }
                            }
                            Card {
                                title: root.t-obs;
                                icon: "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4z M12 2.8v3 M12 18.2v3 M2.8 12h3 M18.2 12h3 M5.5 5.5l2.1 2.1 M16.4 16.4l2.1 2.1 M18.5 5.5l-2.1 2.1 M7.6 16.4l-2.1 2.1";
                                tone: 2;
                                dark: root.dark;
                                fs: root.fs;
                                if root.obs-msg != "": Msg {
                                    text: root.obs-msg;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                CheckRow {
                                    text: root.t-obs-enable;
                                    checked <=> root.obs-enabled;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running;
                                    toggled => { root.obs-dirty = true; }
                                }
                                HorizontalLayout {
                                    spacing: 10px;
                                    Field {
                                        label: root.t-obs-host;
                                        value <=> root.obs-host;
                                        placeholder: "127.0.0.1";
                                        dark: root.dark;
                                        fs: root.fs;
                                        enabled: root.running && root.obs-enabled;
                                        edited => { root.obs-dirty = true; }
                                    }
                                    Field {
                                        label: root.t-obs-port;
                                        value <=> root.obs-port;
                                        placeholder: "4455";
                                        dark: root.dark;
                                        fs: root.fs;
                                        enabled: root.running && root.obs-enabled;
                                        edited => { root.obs-dirty = true; }
                                    }
                                }
                                Field {
                                    label: root.t-obs-password;
                                    value <=> root.obs-password;
                                    placeholder: root.obs-password-placeholder;
                                    password: true;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && root.obs-enabled;
                                    edited => { root.obs-dirty = true; }
                                }
                                Field {
                                    label: root.t-scene-cover;
                                    value <=> root.obs-scene-cover;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && root.obs-enabled;
                                    edited => { root.obs-dirty = true; }
                                }
                                Field {
                                    label: root.t-scene-part;
                                    value <=> root.obs-scene-part;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && root.obs-enabled;
                                    edited => { root.obs-dirty = true; }
                                }
                                Field {
                                    label: root.t-scene-hidden;
                                    value <=> root.obs-scene-hidden;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && root.obs-enabled;
                                    edited => { root.obs-dirty = true; }
                                }
                                if root.scenes-msg != "": Msg {
                                    text: root.scenes-msg;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                VerticalLayout {
                                    spacing: 6px;
                                    accessible-role: list;
                                    accessible-label: root.t-scenes;
                                    for scene in root.scenes: HorizontalLayout {
                                        spacing: 6px;
                                        VerticalLayout {
                                            alignment: center;
                                            Text {
                                                text: scene.name;
                                                font-size: 13.5px * root.fs;
                                                font-weight: 600;
                                                color: root.ink;
                                                overflow: elide;
                                                accessible-role: AccessibleRole.text;
                                                accessible-label: scene.name;
                                            }
                                        }
                                        KitButton {
                                            text: root.t-assign-cover;
                                            label: root.t-scene-cover + ": " + scene.name;
                                            dark: root.dark;
                                            fs: root.fs;
                                            small: true;
                                            enabled: root.running && root.obs-enabled;
                                            clicked => { root.scene-assign(scene.name, "cover"); }
                                        }
                                        KitButton {
                                            text: root.t-assign-part;
                                            label: root.t-scene-part + ": " + scene.name;
                                            dark: root.dark;
                                            fs: root.fs;
                                            small: true;
                                            enabled: root.running && root.obs-enabled;
                                            clicked => { root.scene-assign(scene.name, "part"); }
                                        }
                                        KitButton {
                                            text: root.t-assign-hidden;
                                            label: root.t-scene-hidden + ": " + scene.name;
                                            dark: root.dark;
                                            fs: root.fs;
                                            small: true;
                                            enabled: root.running && root.obs-enabled;
                                            clicked => { root.scene-assign(scene.name, "hidden"); }
                                        }
                                    }
                                }
                                KitButton {
                                    text: root.t-test-obs;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && root.action-busy == "";
                                    clicked => { root.test-obs(); }
                                }
                                KitButton {
                                    text: root.t-obs-save;
                                    primary: true;
                                    dark: root.dark;
                                    fs: root.fs;
                                    enabled: root.running && root.action-busy == "";
                                    clicked => { root.obs-save(); }
                                }
                                KitButton {
                                    text: root.t-obs-clear-password;
                                    danger: true;
                                    dark: root.dark;
                                    fs: root.fs;
                                    small: true;
                                    enabled: root.running && root.action-busy == "";
                                    clicked => { root.confirm-kind = "password"; }
                                }
                                Msg { text: root.t-obs-note; dark: root.dark; fs: root.fs; }
                            }
                            Card {
                                title: root.t-storage;
                                icon: "M12 3v3 M5 6a7 3 0 0 0 14 0 7 3 0 0 0-14 0 M5 6v12a7 3 0 0 0 14 0V6 M5 12a7 3 0 0 0 14 0";
                                dark: root.dark;
                                fs: root.fs;
                                Text { text: root.t-cache + ": " + root.cache-text; font-size: 14px * root.fs; font-weight: 650; color: root.ink; wrap: word-wrap; accessible-role: AccessibleRole.text; accessible-label: root.t-cache + ": " + root.cache-text; }
                                Rectangle {
                                    height: 6px; border-radius: 3px;
                                    background: root.dark ? #263e40 : #e7f0f1;
                                    accessible-role: progress-indicator;
                                    accessible-label: root.t-cache + ": " + root.cache-text;
                                    Rectangle { x: 0px; width: parent.width * min(1, max(0, root.cache-frac)); height: 6px; border-radius: 3px; background: root.cache-frac > 0.9 ? #942924 : #2a6b77; animate width { duration: 240ms; easing: ease-out; } }
                                }
                                if root.storage-msg != "": Msg { text: root.storage-msg; dark: root.dark; fs: root.fs; }
                                HorizontalLayout {
                                    spacing: 8px;
                                    KitButton { text: root.t-free-space; small: true; danger: true; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy == ""; clicked => { root.confirm-kind = "prune"; } }
                                    KitButton { text: root.t-backup-now; small: true; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy == ""; clicked => { root.backup-now(); } }
                                }
                                HorizontalLayout {
                                    spacing: 8px;
                                    KitButton { text: root.t-copy-diag; small: true; dark: root.dark; fs: root.fs; enabled: root.running && root.action-busy == ""; clicked => { root.copy-diagnostics(); } }
                                    KitButton { text: root.t-open-data; small: true; dark: root.dark; fs: root.fs; clicked => { root.open-data-folder(); } }
                                }
                                KitButton { text: root.t-open-logs; small: true; dark: root.dark; fs: root.fs; clicked => { root.open-logs(); } }
                            }
                            Card {
                                title: root.t-log;
                                icon: "M8 6h13 M8 12h13 M8 18h13 M3.5 6h.01 M3.5 12h.01 M3.5 18h.01";
                                dark: root.dark;
                                fs: root.fs;
                                KitButton {
                                    text: root.t-log;
                                    dark: root.dark;
                                    fs: root.fs;
                                    small: true;
                                    checkable: true;
                                    toggle-on: root.show-log;
                                    clicked => { root.show-log = !root.show-log; }
                                }
                                if root.show-log && root.log-lines.length == 0: Msg {
                                    text: root.t-log-empty;
                                    dark: root.dark;
                                    fs: root.fs;
                                }
                                if root.show-log: VerticalLayout {
                                    spacing: 2px;
                                    accessible-role: list;
                                    accessible-label: root.t-log;
                                    for line in root.log-lines: Text {
                                        text: line;
                                        font-size: 11.5px * root.fs;
                                        font-family: "Consolas";
                                        color: root.ink-soft;
                                        wrap: word-wrap;
                                        accessible-role: list-item;
                                        accessible-label: line;
                                    }
                                }
                            }
                        }

                        // ---------- Mais ----------
                        if root.tab == 4: VerticalLayout {
                            spacing: 12px;
                            alignment: start;
                            Card {
                                title: root.t-theme;
                                icon: "M20 14A8 8 0 1 1 10 4a6.5 6.5 0 0 0 10 10z";
                                dark: root.dark;
                                fs: root.fs;
                                SegTrack {
                                    dark: root.dark;
                                    accessible-label: root.t-theme;
                                    SegButton {
                                        text: root.t-system;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.theme-choice == "system";
                                        clicked => { root.theme-choice = "system"; root.theme-changed("system"); }
                                    }
                                    SegButton {
                                        text: root.t-light;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.theme-choice == "light";
                                        clicked => { root.theme-choice = "light"; root.theme-changed("light"); }
                                    }
                                    SegButton {
                                        text: root.t-dark;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.theme-choice == "dark";
                                        clicked => { root.theme-choice = "dark"; root.theme-changed("dark"); }
                                    }
                                }
                                Msg { text: root.t-appearance-note; dark: root.dark; fs: root.fs; }
                                Text {
                                    text: root.t-lang;
                                    font-size: 12px * root.fs;
                                    font-weight: 700;
                                    letter-spacing: 1.2px;
                                    color: root.ink-soft;
                                }
                                SegTrack {
                                    dark: root.dark;
                                    accessible-label: root.t-lang;
                                    SegButton {
                                        text: "Português";
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.lang == "pt";
                                        clicked => { root.lang-changed("pt"); }
                                    }
                                    SegButton {
                                        text: "English";
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.lang == "en";
                                        clicked => { root.lang-changed("en"); }
                                    }
                                }
                                Msg { text: root.t-lang-note; dark: root.dark; fs: root.fs; }
                                Text {
                                    text: root.t-font;
                                    font-size: 12px * root.fs;
                                    font-weight: 700;
                                    letter-spacing: 1.2px;
                                    color: root.ink-soft;
                                }
                                SegTrack {
                                    dark: root.dark;
                                    accessible-label: root.t-font;
                                    SegButton {
                                        text: root.t-font-small;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.font-choice == "small";
                                        clicked => { root.font-choice = "small"; root.font-changed("small"); }
                                    }
                                    SegButton {
                                        text: root.t-font-normal;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.font-choice == "normal";
                                        clicked => { root.font-choice = "normal"; root.font-changed("normal"); }
                                    }
                                    SegButton {
                                        text: root.t-font-large;
                                        dark: root.dark;
                                        fs: root.fs;
                                        selected: root.font-choice == "large";
                                        clicked => { root.font-choice = "large"; root.font-changed("large"); }
                                    }
                                }
                            }
                            KitButton {
                                text: root.t-shutdown;
                                icon: "M12 3v8 M6.3 6a8 8 0 1 0 11.4 0";
                                danger: true;
                                dark: root.dark;
                                fs: root.fs;
                                enabled: root.running && !root.busy;
                                clicked => { root.confirm-kind = "shutdown"; }
                            }
                            KitButton {
                                text: root.t-quit;
                                dark: root.dark;
                                fs: root.fs;
                                clicked => { root.confirm-kind = "quit"; }
                            }
                            Msg { text: root.t-tray-note; dark: root.dark; fs: root.fs; }
                            Card {
                                title: root.t-about;
                                icon: "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18 M12 11v5 M12 8h.01";
                                dark: root.dark;
                                fs: root.fs;
                                Msg { text: root.t-about-body; dark: root.dark; fs: root.fs; }
                                Msg { text: root.t-licenses; dark: root.dark; fs: root.fs; }
                                Rectangle {
                                    height: 60px;
                                    clip: true;
                                    AboutSlint {
                                        width: 190px;
                                        height: 104px;
                                        x: (parent.width - self.width) / 2;
                                        y: -16px;
                                        transform-scale: 0.68;
                                    }
                                }
                            }
                        }
                    }

                    // Tab bar flutuante estilo web: margem, raio 12,
                    // sombra; o conteúdo rola atrás dela e o
                    // padding-bottom do KitScroll garante o fim.
                    if !root.wide: Rectangle {
                        x: 12px;
                        width: parent.width - 24px;
                        y: parent.height - 76px;
                        height: 64px;
                        border-radius: 12px;
                        border-width: 1px;
                        border-color: root.line;
                        background: root.surface;
                        drop-shadow-blur: 18px;
                        drop-shadow-color: root.dark ? #00000066 : #29292926;
                        drop-shadow-offset-y: 6px;
                        animate background { duration: 240ms; easing: ease-out; }
                        HorizontalLayout {
                            padding: 6px;
                            spacing: 4px;
                            accessible-role: tab-list;
                        TabButton {
                            text: root.t-home;
                            icon: "M4 11l8-7 8 7v9a1 1 0 0 1-1 1h-5v-6h-4v6H5a1 1 0 0 1-1-1z";
                            dark: root.dark;
                            fs: root.fs;
                            selected: root.tab == 0;
                            clicked => { root.tab = 0; root.scroll-y = 0; root.tab-changed(0); }
                        }
                        TabButton {
                            text: root.t-meeting;
                            icon: "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18 M12 7v5l3 2";
                            dark: root.dark;
                            fs: root.fs;
                            selected: root.tab == 1;
                            clicked => { root.tab = 1; root.scroll-y = 0; root.tab-changed(1); }
                        }
                        TabButton {
                            text: root.t-pair;
                            icon: "M7 2.5h10v19H7z M11 18.5h2";
                            dark: root.dark;
                            fs: root.fs;
                            selected: root.tab == 2;
                            clicked => { root.tab = 2; root.scroll-y = 0; root.tab-changed(2); }
                        }
                        TabButton {
                            text: root.t-server;
                            icon: "M3 4h18v7H3z M3 13h18v7H3z M7 7.5h.01 M7 16.5h.01";
                            dark: root.dark;
                            fs: root.fs;
                            selected: root.tab == 3;
                            clicked => { root.tab = 3; root.scroll-y = 0; root.tab-changed(3); }
                        }
                        TabButton {
                            text: root.t-more;
                            icon: "M5 12a1.7 1.7 0 1 0 .01 0 M12 12a1.7 1.7 0 1 0 .01 0 M19 12a1.7 1.7 0 1 0 .01 0";
                            dark: root.dark;
                            fs: root.fs;
                            selected: root.tab == 4;
                            clicked => { root.tab = 4; root.scroll-y = 0; root.tab-changed(4); }
                        }
                        }
                    }
                }
                }
            }

            if !root.win-maximized: Rectangle {
                border-width: 1px;
                border-color: root.line;
                background: transparent;
                accessible-role: none;
            }

            // Tooltip dos captions (overlay, alinhado à direita do
            // botão, clampado dentro da janela).
            if CaptionTip.text != "": Rectangle {
                x: max(4px, parent.width - self.width - CaptionTip.right);
                y: 46px;
                width: tip-label.preferred-width + 16px;
                height: tip-label.preferred-height + 10px;
                background: root.dark ? #2b3030 : #292929;
                border-radius: 4px;
                border-width: 1px;
                border-color: root.dark ? #485150 : #d9d5cf;
                accessible-role: none;
                tip-label := Text {
                    x: 8px;
                    y: 5px;
                    text: CaptionTip.text;
                    font-size: 12px;
                    color: #ffffff;
                    accessible-role: none;
                }
            }

            // Toast de feedback (some sozinho em 4s).
            if root.toast-text != "": Rectangle {
                x: (parent.width - self.width) / 2;
                width: min(parent.width - 32px, 520px);
                y: parent.height - (root.wide ? 84px : 156px);
                height: toast-label.preferred-height + 24px;
                border-radius: 12px;
                background: root.dark ? #2b3030 : #292929;
                drop-shadow-blur: 18px;
                drop-shadow-color: #00000059;
                drop-shadow-offset-y: 6px;
                accessible-role: region;
                accessible-label: root.toast-text;
                toast-label := Text {
                    x: 16px; width: parent.width - 32px;
                    y: 12px;
                    text: root.toast-text;
                    font-size: 13.5px * root.fs;
                    color: #ffffff;
                    wrap: word-wrap;
                    accessible-role: AccessibleRole.text;
                    accessible-label: root.toast-text;
                }
                Timer {
                    interval: 4s;
                    running: root.toast-text != "";
                    triggered => { root.toast-text = ""; }
                }
            }

            // Atalhos: Ctrl+1..5 abas, Ctrl+R reiniciar (confirma),
            // F5 atualizar, Esc fecha confirmação.
            FocusScope {
                x: 0px; y: 0px;
                width: parent.width; height: parent.height;
                // Atalhos globais sem virar parada invisível de Tab.
                focus-on-tab-navigation: false;
                focus-on-click: false;
                focus-gained(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = true; }
                }
                focus-lost(reason) => {
                    if (reason == FocusReason.window-activation) { WinActivity.active = false; }
                }
                init => { self.focus(); }
                key-pressed(event) => {
                    if (event.text == Key.Escape && root.confirm-kind != "") {
                        root.confirm-kind = "";
                        return accept;
                    }
                    if (event.modifiers.control && event.text == "1") { root.tab = 0; root.scroll-y = 0; root.tab-changed(0); return accept; }
                    if (event.modifiers.control && event.text == "2") { root.tab = 1; root.scroll-y = 0; root.tab-changed(1); return accept; }
                    if (event.modifiers.control && event.text == "3") { root.tab = 2; root.scroll-y = 0; root.tab-changed(2); return accept; }
                    if (event.modifiers.control && event.text == "4") { root.tab = 3; root.scroll-y = 0; root.tab-changed(3); return accept; }
                    if (event.modifiers.control && event.text == "5") { root.tab = 4; root.scroll-y = 0; root.tab-changed(4); return accept; }
                    if (event.modifiers.control && (event.text == "r" || event.text == "R")) {
                        if (root.running) { root.confirm-kind = "restart"; }
                        return accept;
                    }
                    if (event.text == Key.F5) { root.refresh-now(); return accept; }
                    return reject;
                }
            }

            // Confirmação genérica (reiniciar/encerrar/revogar/liberar). (bottom sheet do /app, centrado aqui).
            if root.confirm-kind != "": Rectangle {
                background: #171a1b7a;
                accessible-role: region;
                accessible-label: root.confirm-kind == "cover" ? root.t-confirm-cover-title : root.confirm-kind == "hide" ? root.t-confirm-hide-title : root.confirm-kind == "part" ? root.t-confirm-part-title : root.confirm-kind == "next" ? root.t-confirm-next-title : root.confirm-kind == "timer-reset" ? root.t-confirm-timer-title : root.confirm-kind == "shutdown" ? root.t-shutdown-title : root.confirm-kind == "restart" ? root.t-confirm-restart-title : root.confirm-kind == "revoke" ? root.t-confirm-revoke-title : root.confirm-kind == "update" ? root.t-confirm-update-title : root.confirm-kind == "password" ? root.t-confirm-password-title : root.confirm-kind == "quit" ? root.t-confirm-quit-title : root.confirm-kind == "alpha" ? root.t-confirm-alpha-title : root.confirm-kind == "tray-close" ? root.t-tray-close-title : root.t-confirm-prune-title;
                TouchArea {
                    clicked => { root.confirm-kind = ""; }
                }
                Rectangle {
                    width: min(parent.width - 32px, 420px);
                    height: sheet.preferred-height;
                    x: (parent.width - self.width) / 2;
                    y: (parent.height - self.height) / 2;
                    border-radius: 12px;
                    border-width: 1px;
                    border-color: root.line;
                    background: root.surface;
                    drop-shadow-blur: 28px;
                    drop-shadow-color: #00000059;
                    drop-shadow-offset-y: 10px;
                    sheet := VerticalLayout {
                        padding: 16px;
                        spacing: 12px;
                        Text {
                            text: root.confirm-kind == "cover" ? root.t-confirm-cover-title : root.confirm-kind == "hide" ? root.t-confirm-hide-title : root.confirm-kind == "part" ? root.t-confirm-part-title : root.confirm-kind == "next" ? root.t-confirm-next-title : root.confirm-kind == "timer-reset" ? root.t-confirm-timer-title : root.confirm-kind == "shutdown" ? root.t-shutdown-title : root.confirm-kind == "restart" ? root.t-confirm-restart-title : root.confirm-kind == "revoke" ? root.t-confirm-revoke-title : root.confirm-kind == "update" ? root.t-confirm-update-title : root.confirm-kind == "password" ? root.t-confirm-password-title : root.confirm-kind == "quit" ? root.t-confirm-quit-title : root.confirm-kind == "alpha" ? root.t-confirm-alpha-title : root.confirm-kind == "tray-close" ? root.t-tray-close-title : root.t-confirm-prune-title;
                            font-size: 19px * root.fs;
                            font-weight: 750;
                            color: root.ink;
                            wrap: word-wrap;
                            accessible-role: AccessibleRole.text;
                            accessible-label: self.text;
                        }
                        Msg { text: root.confirm-kind == "cover" ? root.t-confirm-cover-body : root.confirm-kind == "hide" ? root.t-confirm-hide-body : root.confirm-kind == "part" ? root.t-confirm-part-body + " " + root.meet-selected : root.confirm-kind == "next" ? root.t-confirm-next-body + " " + root.meet-next : root.confirm-kind == "timer-reset" ? root.t-confirm-timer-body : root.confirm-kind == "shutdown" ? root.t-shutdown-body : root.confirm-kind == "restart" ? root.t-confirm-restart-body : root.confirm-kind == "revoke" ? root.t-confirm-revoke-body + " " + root.pending-revoke-name : root.confirm-kind == "update" ? root.t-confirm-update-body : root.confirm-kind == "password" ? root.t-confirm-password-body : root.confirm-kind == "quit" ? root.t-confirm-quit-body : root.confirm-kind == "alpha" ? root.t-confirm-alpha-body : root.confirm-kind == "tray-close" ? root.t-tray-close-body : root.t-confirm-prune-body; dark: root.dark; fs: root.fs; }
                        HorizontalLayout {
                            spacing: 8px;
                            KitButton {
                                text: root.t-cancel;
                                dark: root.dark;
                                fs: root.fs;
                                clicked => { root.confirm-kind = ""; }
                            }
                            KitButton {
                                text: root.confirm-kind == "cover" ? root.t-meet-cover : root.confirm-kind == "hide" ? root.t-meet-hide : root.confirm-kind == "part" ? root.t-meet-show-part : root.confirm-kind == "next" ? root.t-meet-air-next : root.confirm-kind == "timer-reset" ? root.t-meet-reset : root.confirm-kind == "shutdown" ? root.t-shutdown : root.confirm-kind == "restart" ? root.t-restart : root.confirm-kind == "revoke" ? root.t-revoke : root.confirm-kind == "update" ? root.t-apply-now : root.confirm-kind == "password" ? root.t-obs-clear-password : root.confirm-kind == "quit" ? root.t-quit : root.confirm-kind == "alpha" ? root.t-use-alpha : root.confirm-kind == "tray-close" ? root.t-tray-close-action : root.t-free-space;
                                filled-danger: root.confirm-kind != "tray-close";
                                primary: root.confirm-kind == "tray-close";
                                dark: root.dark;
                                fs: root.fs;
                                clicked => {
                                    if (root.confirm-kind == "tray-close") { root.win-close-confirmed(); }
                                    else if (root.confirm-kind == "cover") { root.meet-cover(); }
                                    else if (root.confirm-kind == "hide") { root.meet-hide(); }
                                    else if (root.confirm-kind == "part") { root.meet-show-part(); }
                                    else if (root.confirm-kind == "next") { root.meet-next-cue(); }
                                    else if (root.confirm-kind == "timer-reset") { root.meet-timer-cmd("reset"); }
                                    else if (root.confirm-kind == "shutdown") { root.shutdown-server(); }
                                    else if (root.confirm-kind == "restart") { root.restart-server(); }
                                    else if (root.confirm-kind == "revoke") { root.revoke(root.pending-revoke-id); }
                                    else if (root.confirm-kind == "prune") { root.prune-cache(); }
                                    else if (root.confirm-kind == "update") { root.apply-update(); }
                                    else if (root.confirm-kind == "password") { root.obs-clear-password(); }
                                    else if (root.confirm-kind == "quit") { root.quit(); }
                                    else if (root.confirm-kind == "alpha") { root.channel-changed("alpha"); }
                                    root.confirm-kind = "";
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
use ui::{AppWindow, DeviceItem, SceneItem, Tray};

// ---------------------------------------------------------------------------
// i18n PT/EN (dicionário no Rust, como o app.html faz inline)
// ---------------------------------------------------------------------------

fn tr<'a>(lang: &str, pt: &'a str, en: &'a str) -> &'a str {
    if lang == "en" {
        en
    } else {
        pt
    }
}

struct Texts {
    subtitle: &'static str,
    home: &'static str,
    meeting: &'static str,
    meet_live: &'static str,
    meet_current: &'static str,
    meet_next: &'static str,
    meet_empty: &'static str,
    meet_cover: &'static str,
    meet_hide: &'static str,
    meet_show_part: &'static str,
    meet_prepare_next: &'static str,
    meet_air_next: &'static str,
    meet_timer: &'static str,
    meet_start: &'static str,
    meet_pause: &'static str,
    meet_reset: &'static str,
    meet_note: &'static str,
    confirm_cover_title: &'static str,
    confirm_cover_body: &'static str,
    confirm_hide_title: &'static str,
    confirm_hide_body: &'static str,
    confirm_part_title: &'static str,
    confirm_part_body: &'static str,
    confirm_next_title: &'static str,
    confirm_next_body: &'static str,
    confirm_timer_title: &'static str,
    confirm_timer_body: &'static str,
    pair: &'static str,
    server: &'static str,
    server_card: &'static str,
    more: &'static str,
    week: &'static str,
    week_empty_hint: &'static str,
    pair_need_lan: &'static str,
    open_panel: &'static str,
    remote: &'static str,
    overlay: &'static str,
    version: &'static str,
    address: &'static str,
    uptime: &'static str,
    downloads: &'static str,
    retry: &'static str,
    pair_title: &'static str,
    pair_warn: &'static str,
    step1: &'static str,
    step2: &'static str,
    step3: &'static str,
    qr_placeholder: &'static str,
    qr_expired: &'static str,
    pair_hint: &'static str,
    pair_browser: &'static str,
    permission: &'static str,
    view: &'static str,
    operate: &'static str,
    generate: &'static str,
    copy: &'static str,
    devices_empty: &'static str,
    revoke: &'static str,
    update: &'static str,
    check_update: &'static str,
    apply_now: &'static str,
    channel: &'static str,
    channel_stable: &'static str,
    channel_dev: &'static str,
    channel_alpha: &'static str,
    channel_dev_warning: &'static str,
    channel_alpha_warning: &'static str,
    autostart: &'static str,
    obs: &'static str,
    obs_enable: &'static str,
    obs_host: &'static str,
    obs_port: &'static str,
    obs_password: &'static str,
    scene_cover: &'static str,
    scene_part: &'static str,
    scene_hidden: &'static str,
    obs_save: &'static str,
    obs_clear_password: &'static str,
    obs_note: &'static str,
    scenes: &'static str,
    assign_cover: &'static str,
    assign_part: &'static str,
    assign_hidden: &'static str,
    log: &'static str,
    log_empty: &'static str,
    restart: &'static str,
    restart_confirm: &'static str,
    start_server: &'static str,
    theme: &'static str,
    system: &'static str,
    light: &'static str,
    dark: &'static str,
    lang: &'static str,
    font: &'static str,
    font_small: &'static str,
    font_normal: &'static str,
    font_large: &'static str,
    appearance_note: &'static str,
    lang_note: &'static str,
    tray_note: &'static str,
    shutdown: &'static str,
    shutdown_title: &'static str,
    shutdown_body: &'static str,
    cancel: &'static str,
    about: &'static str,
    about_body: &'static str,
    licenses: &'static str,
    quit: &'static str,
    cache: &'static str,
    clients: &'static str,
    copy_address: &'static str,
    storage: &'static str,
    free_space: &'static str,
    backup_now: &'static str,
    copy_diag: &'static str,
    open_data: &'static str,
    open_logs: &'static str,
    test_obs: &'static str,
    refresh: &'static str,
    shortcuts: &'static str,
    confirm_restart_title: &'static str,
    confirm_restart_body: &'static str,
    confirm_revoke_title: &'static str,
    confirm_revoke_body: &'static str,
    confirm_prune_title: &'static str,
    confirm_prune_body: &'static str,
    confirm_update_title: &'static str,
    confirm_update_body: &'static str,
    confirm_password_title: &'static str,
    confirm_password_body: &'static str,
    confirm_quit_title: &'static str,
    confirm_quit_body: &'static str,
    confirm_alpha_title: &'static str,
    confirm_alpha_body: &'static str,
    use_alpha: &'static str,
    win_minimize: &'static str,
    win_maximize: &'static str,
    win_restore: &'static str,
    win_close: &'static str,
    win_close_tray: &'static str,
    tray_close_title: &'static str,
    tray_close_body: &'static str,
    tray_close_action: &'static str,
}

fn texts(lang: &str) -> Texts {
    if lang == "en" {
        Texts {
            subtitle: "Local meeting panel",
            home: "Home",
            meeting: "Meeting",
            meet_live: "MEETING — LIVE",
            meet_current: "Current part",
            meet_next: "Next",
            meet_empty: "No meeting loaded. Open the panel to choose the week — it will show up here, live.",
            meet_cover: "Show cover",
            meet_hide: "Hide overlay",
            meet_show_part: "Show selected part",
            meet_prepare_next: "Prepare next part",
            meet_air_next: "Next part (goes on air)",
            meet_timer: "TIMER",
            meet_start: "Start",
            meet_pause: "Pause",
            meet_reset: "Reset",
            meet_note: "Same actions as the panel, on the same server: what you do here shows on the overlay (OBS) right away. Lower thirds, media and settings stay in the web panel.",
            confirm_cover_title: "Show the cover?",
            confirm_cover_body: "The cover replaces what is on the overlay; playing media stops.",
            confirm_hide_title: "Hide the overlay?",
            confirm_hide_body: "The overlay goes blank. Hiding the cover starts the opening comments timing; hiding a part starts its timing.",
            confirm_part_title: "Put this part on air?",
            confirm_part_body: "It replaces what is on the overlay:",
            confirm_next_title: "Put the next part on air?",
            confirm_next_body: "The panel is set to air the next part right away:",
            confirm_timer_title: "Reset the timer?",
            confirm_timer_body: "The count goes back to the full duration.",
            pair: "Pair",
            server: "Server",
            server_card: "SERVER",
            more: "More",
            week: "ACTIVE WEEK",
            week_empty_hint: "Open the panel to choose or load the meeting week — it will show up here.",
            pair_need_lan: "The code can only be generated with the local network on and the program restarted — see the steps below.",
            open_panel: "Open panel",
            remote: "Phone control",
            overlay: "Overlay (OBS)",
            version: "Version",
            address: "Address",
            uptime: "Running for",
            downloads: "Downloads",
            retry: "Try again",
            pair_title: "PHONE — PAIRING",
            pair_warn: "Attention: on the local network the connection is HTTP, unencrypted. Turn it on only on the trusted meeting Wi-Fi, never on a public network. The “Operate” permission expires in 12 hours; “View only”, in 30 days.",
            step1: "Turn on the local network and restart the program.",
            step2: "Generate the QR code.",
            step3: "Point the phone camera, on the same Wi-Fi — the QR opens the Meeting Panel app.",
            qr_placeholder: "Generate a code to pair the phone.",
            qr_expired: "Code expired. Generate another one.",
            pair_hint: "QR = app: point the phone camera at the code and it opens the Meeting Panel app already pairing. Without the app, copy the browser link above and open it on the phone. Valid for a few minutes, single use.",
            permission: "Permission",
            view: "View only",
            operate: "Operate",
            generate: "Generate code",
            pair_browser: "Browser link (without the app):",
            copy: "Copy browser link",
            devices_empty: "No phones paired.",
            revoke: "Revoke",
            update: "UPDATE",
            check_update: "Check for updates",
            apply_now: "Update now",
            channel: "Update channel",
            channel_stable: "Stable",
            channel_dev: "Testing",
            channel_alpha: "Alpha",
            channel_dev_warning: "Testing builds may have bugs. Before the first one, the program saves a backup of your settings. To return, choose Stable and install the stable version offered.",
            channel_alpha_warning: "Alpha is the newest code, built on every change: it can break without warning and went through no release review. Use it only for testing; before the first one, the program saves a backup. To return, choose Stable and install the stable version offered.",
            autostart: "START WITH THE SYSTEM",
            obs: "OBS — SWITCH SCENES AUTOMATICALLY",
            obs_enable: "Enable (obs-websocket)",
            obs_host: "Address",
            obs_port: "Port",
            obs_password: "Password",
            scene_cover: "Cover scene",
            scene_part: "Part scene",
            scene_hidden: "Scene when hidden",
            obs_save: "Save OBS",
            obs_clear_password: "Remove saved password",
            obs_note: "Empty scene = do not switch at that moment. The password stays in a separate file, never in settings.",
            scenes: "OBS scenes",
            assign_cover: "Cover",
            assign_part: "Part",
            assign_hidden: "Hidden",
            log: "RECENT LOG",
            log_empty: "No log entries yet.",
            restart: "Restart server",
            restart_confirm: "Confirm server restart",
            start_server: "Start server",
            theme: "THEME ON THIS DEVICE",
            system: "System",
            light: "Light",
            dark: "Dark",
            lang: "LANGUAGE ON THIS DEVICE",
            font: "FONT SIZE",
            font_small: "Small",
            font_normal: "Default",
            font_large: "Large",
            appearance_note: "Applies only on this device, independent of the panel theme.",
            lang_note: "With no choice here, the language follows the PC.",
            tray_note: "Closing this window does not stop the server — it keeps running in the tray (when available).",
            shutdown: "Shut down server",
            shutdown_title: "Shut down the server?",
            shutdown_body: "The panel, the overlay and phone control stop until you open the program again. This window stays open so you can start it again.",
            cancel: "Cancel",
            about: "ABOUT",
            about_body: "Meeting Panel — local panel for meetings in OBS Studio. Full interface in the web panel; this is the native window (no WebView), with the same functions as the app page.",
            licenses: "Third-party licenses: see THIRD-PARTY-NOTICES.md in the repository.",
            quit: "Quit and stop the server",
            cache: "Media cache",
            clients: "Paired phones",
            copy_address: "Copy address",
            storage: "STORAGE & BACKUP",
            free_space: "Free up space",
            backup_now: "Quick backup",
            copy_diag: "Copy diagnostics",
            open_data: "Open data folder",
            open_logs: "Open logs folder",
            test_obs: "Test OBS connection",
            refresh: "Refresh",
            shortcuts: "Ctrl+1-5 tabs · Ctrl+R restart · F5 refresh",
            confirm_restart_title: "Restart the server?",
            confirm_restart_body: "Panel, overlay and phone control drop for a few seconds. Do not restart during the meeting.",
            confirm_revoke_title: "Revoke this phone?",
            confirm_revoke_body: "It loses access right away and must pair again:",
            confirm_prune_title: "Free up space?",
            confirm_prune_body: "Expired cache and old weeks are removed. The active week is never deleted.",
            confirm_update_title: "Update now?",
            confirm_update_body: "The new version downloads, installs and restarts the server. Do not update during the meeting.",
            confirm_password_title: "Remove the OBS password?",
            confirm_password_body: "The saved password is deleted and must be typed again to reconnect.",
            confirm_quit_title: "Quit and stop the server?",
            confirm_quit_body: "Panel, overlay and phone control stop until you open Meeting Panel again.",
            confirm_alpha_title: "Use the Alpha channel?",
            confirm_alpha_body: "Use the Alpha channel (newest, unstable)? It can break without warning. Before the first install the program saves a backup, and you can return to Stable afterwards.",
            use_alpha: "Use Alpha",
            win_minimize: "Minimize",
            win_maximize: "Maximize",
            win_restore: "Restore",
            win_close: "Close",
            win_close_tray: "Close (keeps running in the tray)",
            tray_close_title: "Closing keeps it in the tray",
            tray_close_body: "The window closes, but the server keeps running in the tray — panel, overlay and phone control stay up. To quit for real, use Quit in the tray menu or in More. This notice shows only once.",
            tray_close_action: "Close window",
        }
    } else {
        Texts {
            subtitle: "Painel local da reunião",
            home: "Início",
            meeting: "Reunião",
            meet_live: "REUNIÃO — AO VIVO",
            meet_current: "Parte atual",
            meet_next: "Próxima",
            meet_empty: "Nenhuma reunião carregada. Abra o painel para escolher a semana — ela aparece aqui, ao vivo.",
            meet_cover: "Exibir capa",
            meet_hide: "Ocultar overlay",
            meet_show_part: "Exibir parte selecionada",
            meet_prepare_next: "Preparar próxima parte",
            meet_air_next: "Próxima parte (põe no ar)",
            meet_timer: "TEMPORIZADOR",
            meet_start: "Iniciar",
            meet_pause: "Pausar",
            meet_reset: "Zerar",
            meet_note: "Mesmas ações do painel, no mesmo servidor: o que você faz aqui aparece no overlay (OBS) na hora. Lower thirds, mídias e configurações continuam no painel web.",
            confirm_cover_title: "Exibir a capa?",
            confirm_cover_body: "A capa substitui o que está no overlay; mídia tocando para.",
            confirm_hide_title: "Ocultar o overlay?",
            confirm_hide_body: "O overlay fica vazio. Ocultar a capa inicia a contagem dos comentários iniciais; ocultar uma parte inicia a contagem dela.",
            confirm_part_title: "Pôr esta parte no ar?",
            confirm_part_body: "Ela substitui o que está no overlay:",
            confirm_next_title: "Pôr a próxima parte no ar?",
            confirm_next_body: "O painel está configurado para pôr a próxima parte no ar na hora:",
            confirm_timer_title: "Zerar o temporizador?",
            confirm_timer_body: "A contagem volta para a duração cheia.",
            pair: "Parear",
            server: "Servidor",
            server_card: "SERVIDOR",
            more: "Mais",
            week: "SEMANA ATIVA",
            week_empty_hint: "Abra o painel para escolher ou carregar a semana da reunião — ela aparece aqui depois.",
            pair_need_lan: "O código só pode ser gerado com a rede local ligada e o programa reiniciado — veja os passos abaixo.",
            open_panel: "Abrir painel",
            remote: "Controle no celular",
            overlay: "Overlay (OBS)",
            version: "Versão",
            address: "Endereço",
            uptime: "No ar há",
            downloads: "Downloads",
            retry: "Tentar de novo",
            pair_title: "CELULAR — PAREAMENTO",
            pair_warn: "Atenção: na rede local a conexão é HTTP, sem criptografia. Ligue só no Wi-Fi de confiança da reunião, nunca em rede pública. A permissão “Operar” expira em 12 horas; “Só ver”, em 30 dias.",
            step1: "Ligue a rede local e reinicie o programa.",
            step2: "Gere o código QR.",
            step3: "Aponte a câmera do celular, no mesmo Wi-Fi — o QR abre o app Meeting Panel.",
            qr_placeholder: "Gere um código para parear o celular.",
            qr_expired: "Código expirado. Gere outro.",
            pair_hint: "QR = app: aponte a câmera do celular para o código e ele abre o app Meeting Panel já pareando. Sem o app, copie o link do navegador acima e abra no celular. Vale por poucos minutos, uso único.",
            permission: "Permissão",
            view: "Só ver",
            operate: "Operar",
            generate: "Gerar código",
            pair_browser: "Link para o navegador (sem o app):",
            copy: "Copiar link do navegador",
            devices_empty: "Nenhum celular pareado.",
            revoke: "Revogar",
            update: "ATUALIZAÇÃO",
            check_update: "Verificar atualização",
            apply_now: "Atualizar agora",
            channel: "Canal de atualização",
            channel_stable: "Estável",
            channel_dev: "Teste",
            channel_alpha: "Alpha",
            channel_dev_warning: "Versões de teste podem ter erros. Antes da primeira, o programa guarda um backup das configurações. Para voltar, escolha Estável e instale a versão estável oferecida.",
            channel_alpha_warning: "Alpha é o código mais novo, compilado a cada mudança: pode quebrar sem aviso e não passou por nenhuma revisão de versão. Use só para testar; antes da primeira, o programa guarda um backup. Para voltar, escolha Estável e instale a versão estável oferecida.",
            autostart: "INICIAR COM O SISTEMA",
            obs: "OBS — TROCAR CENA AUTOMATICAMENTE",
            obs_enable: "Ligar (obs-websocket)",
            obs_host: "Endereço",
            obs_port: "Porta",
            obs_password: "Senha",
            scene_cover: "Cena da capa",
            scene_part: "Cena da parte",
            scene_hidden: "Cena ao ocultar",
            obs_save: "Salvar OBS",
            obs_clear_password: "Remover senha guardada",
            obs_note: "Cena vazia = não trocar naquele momento. A senha fica em arquivo separado, nunca nas configurações.",
            scenes: "Cenas do OBS",
            assign_cover: "Capa",
            assign_part: "Parte",
            assign_hidden: "Ocultar",
            log: "REGISTRO RECENTE",
            log_empty: "Sem registros ainda.",
            restart: "Reiniciar servidor",
            restart_confirm: "Confirmar reinício do servidor",
            start_server: "Iniciar servidor",
            theme: "TEMA DESTE APARELHO",
            system: "Sistema",
            light: "Claro",
            dark: "Escuro",
            lang: "IDIOMA DESTE APARELHO",
            font: "TAMANHO DA FONTE",
            font_small: "Pequena",
            font_normal: "Padrão",
            font_large: "Grande",
            appearance_note: "Vale só neste aparelho, independente do tema do painel.",
            lang_note: "Sem escolha aqui, o idioma segue o do PC.",
            tray_note: "Fechar esta janela não encerra o servidor — ele continua na bandeja (quando disponível).",
            shutdown: "Encerrar servidor",
            shutdown_title: "Encerrar o servidor?",
            shutdown_body: "O painel, o overlay e o controle pelo celular param até você abrir o programa de novo. Esta janela fica aberta para você ligar de novo.",
            cancel: "Cancelar",
            about: "SOBRE",
            about_body: "Meeting Panel — painel local para reuniões no OBS Studio. Interface completa no painel web; esta é a janela nativa (sem WebView), com as mesmas funções da página do app.",
            licenses: "Licenças de terceiros: veja THIRD-PARTY-NOTICES.md no repositório.",
            quit: "Sair e parar o servidor",
            cache: "Cache de mídias",
            clients: "Celulares pareados",
            copy_address: "Copiar endereço",
            storage: "ESPAÇO E BACKUP",
            free_space: "Liberar espaço",
            backup_now: "Backup rápido",
            copy_diag: "Copiar diagnósticos",
            open_data: "Abrir pasta de dados",
            open_logs: "Abrir pasta de logs",
            test_obs: "Testar conexão com o OBS",
            refresh: "Atualizar",
            shortcuts: "Ctrl+1-5 abas · Ctrl+R reiniciar · F5 atualizar",
            confirm_restart_title: "Reiniciar o servidor?",
            confirm_restart_body: "Painel, overlay e celular caem por alguns segundos. Não reinicie no meio da reunião.",
            confirm_revoke_title: "Revogar este celular?",
            confirm_revoke_body: "Ele perde o acesso na hora e precisa parear de novo:",
            confirm_prune_title: "Liberar espaço?",
            confirm_prune_body: "Cache vencido e semanas antigas são removidos. A semana ativa nunca é apagada.",
            confirm_update_title: "Atualizar agora?",
            confirm_update_body: "A versão nova baixa, instala e reinicia o servidor. Não atualize no meio da reunião.",
            confirm_password_title: "Remover a senha do OBS?",
            confirm_password_body: "A senha guardada é apagada e precisa ser digitada de novo para reconectar.",
            confirm_quit_title: "Sair e parar o servidor?",
            confirm_quit_body: "Painel, overlay e celular param até você abrir o Meeting Panel de novo.",
            confirm_alpha_title: "Usar o canal Alpha?",
            confirm_alpha_body: "Usar o canal Alpha (mais novo, instável)? Ele pode quebrar sem aviso. Antes da primeira instalação o programa guarda um backup, e dá para voltar ao Estável depois.",
            use_alpha: "Usar Alpha",
            win_minimize: "Minimizar",
            win_maximize: "Maximizar",
            win_restore: "Restaurar",
            win_close: "Fechar",
            win_close_tray: "Fechar (continua na bandeja)",
            tray_close_title: "Fechar continua na bandeja",
            tray_close_body: "A janela fecha, mas o servidor continua rodando na bandeja — painel, overlay e celular seguem no ar. Para sair de verdade, use Sair no menu da bandeja ou em Mais. Este aviso aparece uma vez só.",
            tray_close_action: "Fechar janela",
        }
    }
}

fn view_title(lang: &str, tab: i32) -> String {
    let t = texts(lang);
    match tab {
        1 => t.meeting.to_string(),
        2 => tr(lang, "Parear celular", "Pair phone").to_string(),
        3 => t.server.to_string(),
        4 => t.more.to_string(),
        _ => t.home.to_string(),
    }
}

fn apply_texts(app: &AppWindow, lang: &str) {
    let t = texts(lang);
    let set = |value: &str| SharedString::from(value);
    app.set_t_subtitle(set(t.subtitle));
    app.set_t_home(set(t.home));
    app.set_t_meeting(set(t.meeting));
    app.set_t_meet_live(set(t.meet_live));
    app.set_t_meet_current(set(t.meet_current));
    app.set_t_meet_next(set(t.meet_next));
    app.set_t_meet_empty(set(t.meet_empty));
    app.set_t_meet_cover(set(t.meet_cover));
    app.set_t_meet_hide(set(t.meet_hide));
    app.set_t_meet_show_part(set(t.meet_show_part));
    app.set_t_meet_prepare_next(set(t.meet_prepare_next));
    app.set_t_meet_air_next(set(t.meet_air_next));
    app.set_t_meet_timer(set(t.meet_timer));
    app.set_t_meet_start(set(t.meet_start));
    app.set_t_meet_pause(set(t.meet_pause));
    app.set_t_meet_reset(set(t.meet_reset));
    app.set_t_meet_note(set(t.meet_note));
    app.set_t_confirm_cover_title(set(t.confirm_cover_title));
    app.set_t_confirm_cover_body(set(t.confirm_cover_body));
    app.set_t_confirm_hide_title(set(t.confirm_hide_title));
    app.set_t_confirm_hide_body(set(t.confirm_hide_body));
    app.set_t_confirm_part_title(set(t.confirm_part_title));
    app.set_t_confirm_part_body(set(t.confirm_part_body));
    app.set_t_confirm_next_title(set(t.confirm_next_title));
    app.set_t_confirm_next_body(set(t.confirm_next_body));
    app.set_t_confirm_timer_title(set(t.confirm_timer_title));
    app.set_t_confirm_timer_body(set(t.confirm_timer_body));
    app.set_t_pair(set(t.pair));
    app.set_t_server(set(t.server));
    app.set_t_server_card(set(t.server_card));
    app.set_t_more(set(t.more));
    app.set_t_week(set(t.week));
    app.set_t_week_empty_hint(set(t.week_empty_hint));
    app.set_t_pair_need_lan(set(t.pair_need_lan));
    app.set_t_open_panel(set(t.open_panel));
    app.set_t_remote(set(t.remote));
    app.set_t_overlay(set(t.overlay));
    app.set_t_version(set(t.version));
    app.set_t_address(set(t.address));
    app.set_t_uptime(set(t.uptime));
    app.set_t_downloads(set(t.downloads));
    app.set_t_retry(set(t.retry));
    app.set_t_pair_title(set(t.pair_title));
    app.set_t_pair_warn(set(t.pair_warn));
    app.set_t_step1(set(t.step1));
    app.set_t_step2(set(t.step2));
    app.set_t_step3(set(t.step3));
    app.set_t_qr_placeholder(set(t.qr_placeholder));
    app.set_t_qr_expired(set(t.qr_expired));
    app.set_t_pair_hint(set(t.pair_hint));
    app.set_t_pair_browser(set(t.pair_browser));
    app.set_t_permission(set(t.permission));
    app.set_t_view(set(t.view));
    app.set_t_operate(set(t.operate));
    app.set_t_generate(set(t.generate));
    app.set_t_copy(set(t.copy));
    app.set_t_devices_empty(set(t.devices_empty));
    app.set_t_revoke(set(t.revoke));
    app.set_t_update(set(t.update));
    app.set_t_check_update(set(t.check_update));
    app.set_t_apply_now(set(t.apply_now));
    app.set_t_channel(set(t.channel));
    app.set_t_channel_stable(set(t.channel_stable));
    app.set_t_channel_dev(set(t.channel_dev));
    app.set_t_channel_alpha(set(t.channel_alpha));
    app.set_t_channel_dev_warning(set(t.channel_dev_warning));
    app.set_t_channel_alpha_warning(set(t.channel_alpha_warning));
    app.set_t_autostart(set(t.autostart));
    app.set_t_obs(set(t.obs));
    app.set_t_obs_enable(set(t.obs_enable));
    app.set_t_obs_host(set(t.obs_host));
    app.set_t_obs_port(set(t.obs_port));
    app.set_t_obs_password(set(t.obs_password));
    app.set_t_scene_cover(set(t.scene_cover));
    app.set_t_scene_part(set(t.scene_part));
    app.set_t_scene_hidden(set(t.scene_hidden));
    app.set_t_obs_save(set(t.obs_save));
    app.set_t_obs_clear_password(set(t.obs_clear_password));
    app.set_t_obs_note(set(t.obs_note));
    app.set_t_scenes(set(t.scenes));
    app.set_t_assign_cover(set(t.assign_cover));
    app.set_t_assign_part(set(t.assign_part));
    app.set_t_assign_hidden(set(t.assign_hidden));
    app.set_t_log(set(t.log));
    app.set_t_log_empty(set(t.log_empty));
    app.set_t_restart(set(t.restart));
    app.set_t_restart_confirm(set(t.restart_confirm));
    app.set_t_start_server(set(t.start_server));
    app.set_t_theme(set(t.theme));
    app.set_t_system(set(t.system));
    app.set_t_light(set(t.light));
    app.set_t_dark(set(t.dark));
    app.set_t_lang(set(t.lang));
    app.set_t_font(set(t.font));
    app.set_t_font_small(set(t.font_small));
    app.set_t_font_normal(set(t.font_normal));
    app.set_t_font_large(set(t.font_large));
    app.set_t_appearance_note(set(t.appearance_note));
    app.set_t_lang_note(set(t.lang_note));
    app.set_t_tray_note(set(t.tray_note));
    app.set_t_shutdown(set(t.shutdown));
    app.set_t_shutdown_title(set(t.shutdown_title));
    app.set_t_shutdown_body(set(t.shutdown_body));
    app.set_t_cancel(set(t.cancel));
    app.set_t_about(set(t.about));
    app.set_t_about_body(set(t.about_body));
    app.set_t_licenses(set(t.licenses));
    app.set_t_quit(set(t.quit));
    app.set_t_cache(set(t.cache));
    app.set_t_clients(set(t.clients));
    app.set_t_copy_address(set(t.copy_address));
    app.set_t_storage(set(t.storage));
    app.set_t_free_space(set(t.free_space));
    app.set_t_backup_now(set(t.backup_now));
    app.set_t_copy_diag(set(t.copy_diag));
    app.set_t_open_data(set(t.open_data));
    app.set_t_open_logs(set(t.open_logs));
    app.set_t_test_obs(set(t.test_obs));
    app.set_t_refresh(set(t.refresh));
    app.set_t_shortcuts(set(t.shortcuts));
    app.set_t_confirm_restart_title(set(t.confirm_restart_title));
    app.set_t_confirm_restart_body(set(t.confirm_restart_body));
    app.set_t_confirm_revoke_title(set(t.confirm_revoke_title));
    app.set_t_confirm_revoke_body(set(t.confirm_revoke_body));
    app.set_t_confirm_prune_title(set(t.confirm_prune_title));
    app.set_t_confirm_prune_body(set(t.confirm_prune_body));
    app.set_t_confirm_update_title(set(t.confirm_update_title));
    app.set_t_confirm_update_body(set(t.confirm_update_body));
    app.set_t_confirm_password_title(set(t.confirm_password_title));
    app.set_t_confirm_password_body(set(t.confirm_password_body));
    app.set_t_confirm_quit_title(set(t.confirm_quit_title));
    app.set_t_confirm_quit_body(set(t.confirm_quit_body));
    app.set_t_confirm_alpha_title(set(t.confirm_alpha_title));
    app.set_t_confirm_alpha_body(set(t.confirm_alpha_body));
    app.set_t_use_alpha(set(t.use_alpha));
    app.set_t_win_minimize(set(t.win_minimize));
    app.set_t_win_maximize(set(t.win_maximize));
    app.set_t_win_restore(set(t.win_restore));
    app.set_t_win_close(set(t.win_close));
    app.set_t_win_close_tray(set(t.win_close_tray));
    app.set_t_tray_close_title(set(t.tray_close_title));
    app.set_t_tray_close_body(set(t.tray_close_body));
    app.set_t_tray_close_action(set(t.tray_close_action));
    app.set_view_title(SharedString::from(view_title(lang, app.get_tab())));
}

// ---------------------------------------------------------------------------
// View-model: parse fora da UI (mesmas regras de exibição do app.html)
// ---------------------------------------------------------------------------

fn text_of(value: &Value, key: &str) -> String {
    value[key].as_str().unwrap_or("").to_string()
}
fn bool_of(value: &Value, key: &str) -> bool {
    value[key].as_bool().unwrap_or(false)
}

fn uptime_text(seconds: u64) -> String {
    let (d, h, m, s) = (
        seconds / 86400,
        seconds % 86400 / 3600,
        seconds % 3600 / 60,
        seconds % 60,
    );
    let mut parts = Vec::new();
    if d > 0 {
        parts.push(format!("{d}d"));
    }
    if h > 0 {
        parts.push(format!("{h}h"));
    }
    if m > 0 {
        parts.push(format!("{m}min"));
    }
    parts.push(format!("{s}s"));
    parts.join(" ")
}

const PROFILE_COLORS: [&str; 6] = [
    "#2a6b77", "#942924", "#ab7800", "#577375", "#4f2b0f", "#345050",
];

fn profile_color(raw: &str) -> slint::Color {
    let hex = if PROFILE_COLORS.contains(&raw) {
        raw
    } else {
        "#2a6b77"
    };
    let channel = |at: usize| {
        hex.get(at..at + 2)
            .and_then(|part| u8::from_str_radix(part, 16).ok())
            .unwrap_or(0)
    };
    slint::Color::from_rgb_u8(channel(1), channel(3), channel(5))
}

/// Fatia ISO só com dígitos/separadores nos lugares certos: resposta
/// estranha do servidor vira texto vazio, nunca panic no worker
/// (slicing em fronteira não-UTF8 derrubava a thread de comandos).
fn iso_part(raw: &str, range: std::ops::Range<usize>) -> Option<&str> {
    let part = raw.get(range)?;
    part.bytes().all(|b| b.is_ascii_digit()).then_some(part)
}

fn iso_seen_text(raw: &str) -> String {
    // "2026-12-19T15:04:..." -> "19/12 15:04"
    match (
        iso_part(raw, 8..10),
        iso_part(raw, 5..7),
        iso_part(raw, 11..13),
        iso_part(raw, 14..16),
    ) {
        (Some(day), Some(month), Some(hour), Some(minute))
            if raw.get(4..5) == Some("-") && raw.get(7..8) == Some("-") =>
        {
            format!("{day}/{month} {hour}:{minute}")
        }
        _ => String::new(),
    }
}

fn iso_date_text(raw: &str) -> String {
    match (
        iso_part(raw, 8..10),
        iso_part(raw, 5..7),
        iso_part(raw, 0..4),
    ) {
        (Some(day), Some(month), Some(year))
            if raw.get(4..5) == Some("-") && raw.get(7..8) == Some("-") =>
        {
            format!("{day}/{month}/{year}")
        }
        _ => String::new(),
    }
}

#[derive(Default)]
struct StatusVm {
    seal: String,
    air_text: String,
    air_kind: String,
    profile_name: String,
    profile_color: String,
    week_title: String,
    week_detail: String,
    week_loaded: bool,
    version: String,
    address: String,
    uptime: String,
    downloads: String,
    cache_text: String,
    cache_frac: f32,
    lan_desired: bool,
    mdns_desired: bool,
    lan_bound: bool,
    lan_msg: String,
    lan_btn: String,
    mdns_btn: String,
    autostart_msg: String,
    autostart_btn: String,
    autostart_hint: String,
    autostart_supported: bool,
    autostart_on: bool,
    autostart_active: bool,
    obs_msg: String,
    obs_enabled: bool,
    obs_host: String,
    obs_port: String,
    obs_password_placeholder: String,
    obs_scene_cover: String,
    obs_scene_part: String,
    obs_scene_hidden: String,
    update_channel: String,
    update_progress_visible: bool,
    update_progress_frac: f32,
    update_progress_text: String,
    log_lines: Vec<String>,
}

/// Barra de progresso da atualização a partir de `updateProgress` do
/// /api/app/status: (visível, fração 0..1 ou -1 indeterminado, texto).
/// Percentual só quando o servidor tem total real; fases sem bytes
/// (consultar/verificar/instalar) são indeterminadas com texto da fase.
fn update_progress_vm(progress: &Value, lang: &str) -> (bool, f32, String) {
    let written = progress["writtenBytes"].as_u64().unwrap_or(0);
    let total = progress["totalBytes"].as_u64().unwrap_or(0);
    match text_of(progress, "phase").as_str() {
        "checking" => (
            true,
            -1.0,
            tr(lang, "Consultando o GitHub…", "Checking GitHub…").into(),
        ),
        "downloading" => match progress["percent"].as_u64() {
            Some(percent) => (
                true,
                (percent.min(100) as f32) / 100.0,
                if lang == "en" {
                    format!(
                        "Downloading the update… {percent}% ({} of {})",
                        fmt_bytes(written),
                        fmt_bytes(total)
                    )
                } else {
                    format!(
                        "Baixando a atualização… {percent}% ({} de {})",
                        fmt_bytes(written),
                        fmt_bytes(total)
                    )
                },
            ),
            None => (
                true,
                -1.0,
                if written > 0 {
                    if lang == "en" {
                        format!("Downloading the update… {}", fmt_bytes(written))
                    } else {
                        format!("Baixando a atualização… {}", fmt_bytes(written))
                    }
                } else {
                    tr(lang, "Baixando a atualização…", "Downloading the update…").into()
                },
            ),
        },
        "verifying" => (
            true,
            -1.0,
            tr(
                lang,
                "Conferindo o download (SHA-256)…",
                "Verifying the download (SHA-256)…",
            )
            .into(),
        ),
        "installing" => (
            true,
            -1.0,
            tr(
                lang,
                "Instalando… o servidor reinicia sozinho.",
                "Installing… the server restarts on its own.",
            )
            .into(),
        ),
        // idle/done/failed/ausente: a mensagem do card já conta o fim.
        _ => (false, -1.0, String::new()),
    }
}

/// Canal válido do status: dev/alpha ficam, qualquer outro valor
/// (ausente, antigo, estranho) cai para Estável — mesma regra do
/// servidor (selfupdate::channel_of) e do painel.
fn valid_channel(raw: &str) -> &'static str {
    match raw {
        "dev" => "dev",
        "alpha" => "alpha",
        _ => "stable",
    }
}

fn channel_name(lang: &str, channel: &str) -> &'static str {
    let t = texts(lang);
    match channel {
        "dev" => t.channel_dev,
        "alpha" => t.channel_alpha,
        _ => t.channel_stable,
    }
}

/// Trocar de canal limpa o resultado anterior; esta mensagem ocupa o
/// lugar dele e aponta o próximo passo (verificar no canal novo).
fn channel_saved_text(lang: &str, channel: &str) -> String {
    let name = channel_name(lang, channel);
    if lang == "en" {
        format!("Channel changed to {name}.")
    } else {
        format!("Canal alterado para {name}.")
    }
}

fn lan_texts(d: &Value, lang: &str) -> (String, String, String) {
    let lan_desired = bool_of(d, "lanEnabled");
    let mdns_desired = bool_of(d, "mdnsEnabled");
    let lan_bound = bool_of(d, "lanBound");
    let mdns_bound = bool_of(d, "mdnsBound");
    let lan_url = text_of(d, "lanUrl");
    // Desejado (settings) × efetivo (este boot), nos dois sentidos:
    // ligar/desligar só vale ao reiniciar — igual ao app.html.
    let mut msg = if lan_bound && lan_desired {
        let mut text = tr(lang, "Rede local ligada", "Local network on").to_string();
        if !lan_url.is_empty() {
            text.push_str(" · ");
            text.push_str(&lan_url);
        }
        if d["lanIpValid"] == false {
            text.push_str(tr(lang,
                " — atenção: este computador não está numa rede local (sem Wi-Fi/cabo, ou só VPN); o QR não vai funcionar até conectar na mesma rede do celular.",
                " — warning: this computer is not on a local network (no Wi-Fi/cable, or VPN only); the QR will not work until it joins the phone's network."));
        }
        text
    } else if lan_bound && !lan_desired {
        tr(lang,
            "Rede local ainda ligada neste uso, mas desligada nas configurações — reinicie o programa para desligar de vez.",
            "Local network still on in this run, but off in settings — restart the program to turn it off for good.")
            .to_string()
    } else if !lan_bound && lan_desired {
        tr(
            lang,
            "Rede local ligada nas configurações — reinicie o programa para valer.",
            "Local network on in settings — restart the program for it to take effect.",
        )
        .to_string()
    } else {
        tr(lang,
            "Rede local desligada: só este computador acessa. Ligar vale ao reiniciar.",
            "Local network off: only this computer can access. Turning it on takes effect on restart.")
            .to_string()
    };
    msg.push_str(if mdns_bound && mdns_desired {
        tr(lang,
            " Descoberta automática ativa: o app acha este PC na rede.",
            " Automatic discovery active: the app finds this PC on the network.")
    } else if mdns_bound && !mdns_desired {
        tr(lang,
            " Descoberta automática ainda ativa neste uso — reinicie para desligar.",
            " Automatic discovery still active in this run — restart to turn it off.")
    } else if !mdns_bound && mdns_desired && lan_bound {
        tr(lang,
            " Descoberta automática ligada nas configurações, mas não subiu (porta 5353 ocupada?); o QR continua valendo.",
            " Automatic discovery on in settings, but it did not start (port 5353 busy?); the QR still works.")
    } else if !mdns_bound && mdns_desired {
        tr(lang,
            " Descoberta automática ligada nas configurações — vale ao reiniciar com a rede local.",
            " Automatic discovery on in settings — takes effect on restart with the local network.")
    } else {
        ""
    });
    let lan_btn = if lan_desired {
        tr(lang, "Desligar rede local", "Turn off local network")
    } else {
        tr(lang, "Ligar rede local", "Turn on local network")
    }
    .to_string();
    let mdns_btn = if mdns_desired {
        tr(
            lang,
            "Desligar descoberta automática",
            "Turn off automatic discovery",
        )
    } else {
        tr(
            lang,
            "Ligar descoberta automática",
            "Turn on automatic discovery",
        )
    }
    .to_string();
    (msg, lan_btn, mdns_btn)
}

fn autostart_texts(d: &Value, lang: &str, port: u16) -> (String, String, String, bool, bool, bool) {
    let a = &d["autostart"];
    let supported = bool_of(a, "supported");
    let enabled = bool_of(a, "enabled");
    let active = bool_of(a, "active");
    let linux = text_of(a, "os") == "linux";
    let local_app = format!("http://127.0.0.1:{port}/app");
    // Rótulo-verbo, sem aria-pressed no web: o botão diz o que faz; a
    // linha de status diz o estado. Aqui o toggle-on acompanha o ativo.
    let btn = if active {
        tr(
            lang,
            "Desligar início automático",
            "Turn off automatic start",
        )
    } else if enabled {
        tr(lang, "Ativar início automático", "Activate automatic start")
    } else {
        tr(lang, "Ligar início automático", "Turn on automatic start")
    }
    .to_string();
    let hint = if linux {
        if lang == "en" {
            format!("Optional and off by default. When on, the server starts in the background when you sign in, with no window. To open this screen again, run Meeting Panel again or open {local_app} on this computer.")
        } else {
            format!("Opcional e desligado por padrão. Ligado, o servidor abre em segundo plano ao entrar no sistema, sem janela. Para reabrir esta tela, execute o Meeting Panel de novo ou acesse {local_app} neste computador.")
        }
    } else {
        tr(lang,
            "Opcional e desligado por padrão. Ligado, o Meeting Panel abre só na bandeja ao entrar no Windows, sem janela nem navegador. Use o ícone da bandeja para reabrir.",
            "Optional and off by default. When on, Meeting Panel opens only in the tray when you sign in to Windows, with no window or browser. Click the tray icon to reopen it.")
            .to_string()
    };
    let msg = if !supported {
        tr(
            lang,
            "Não suportado neste sistema.",
            "Not supported on this system.",
        )
        .to_string()
    } else if enabled && active {
        if linux {
            if lang == "en" {
                format!("On: the server starts in the background when you sign in, with no window. Open {local_app} on this computer to get back here.")
            } else {
                format!("Ligado: o servidor abre em segundo plano ao entrar no sistema, sem janela. Para voltar a esta tela, acesse {local_app} neste computador.")
            }
        } else {
            tr(
                lang,
                "Ligado: abre na bandeja ao entrar no Windows.",
                "On: it opens in the tray when you sign in to Windows.",
            )
            .to_string()
        }
    } else if enabled && !active {
        tr(lang,
            "Ligado nas configurações, mas não está ativo no sistema (removido ou desligado fora do programa, ou restaurado de um backup). Use o botão para ativar de novo.",
            "On in settings, but not active in the system (removed or turned off outside the program, or restored from a backup). Use the button to activate it again.")
            .to_string()
    } else if !enabled && active {
        tr(lang,
            "Ativo no sistema, mas desligado nas configurações. Desligue aqui para alinhar os dois.",
            "Active in the system, but off in settings. Turn it off here to align both.")
            .to_string()
    } else {
        tr(
            lang,
            "Desligado: o programa só abre quando você abre.",
            "Off: the program only opens when you open it.",
        )
        .to_string()
    };
    (msg, btn, hint, supported, enabled, active)
}

fn fmt_bytes(bytes: u64) -> String {
    const GB: f64 = 1073741824.0;
    const MB: f64 = 1048576.0;
    if bytes as f64 >= GB {
        format!("{:.1} GB", bytes as f64 / GB)
    } else if bytes as f64 >= MB {
        format!("{:.0} MB", bytes as f64 / MB)
    } else if bytes >= 1024 {
        format!("{} KB", bytes / 1024)
    } else {
        format!("{bytes} B")
    }
}

fn parse_status(d: &Value, lang: &str, port: u16) -> StatusVm {
    let mut vm = StatusVm {
        seal: format!(
            "{} 127.0.0.1:{}",
            tr(lang, "Rodando em", "Running at"),
            d["port"].as_u64().unwrap_or(port as u64)
        ),
        ..Default::default()
    };
    let rehearsal = d["operation"]["rehearsal"] == true;
    let on_air = d["overlay"]["visible"] == true;
    if rehearsal {
        vm.air_kind = "rehearsal".into();
        vm.air_text = tr(lang, "ENSAIO", "REHEARSAL").into();
    } else if on_air {
        vm.air_kind = "onair".into();
        vm.air_text = tr(lang, "No ar", "On air").into();
    }
    if let Some(profiles) = d["profiles"].as_array() {
        if let Some(active) = profiles
            .iter()
            .find(|p| p["id"].as_str() == d["activeProfileId"].as_str())
        {
            vm.profile_name = {
                let name = text_of(active, "name");
                if name.is_empty() {
                    text_of(&active["congregation"], "name")
                } else {
                    name
                }
            };
            vm.profile_color = text_of(active, "color");
        }
    }
    let m = &d["meeting"];
    let week = m["week"].as_i64().unwrap_or(0);
    let kind = match text_of(m, "type").as_str() {
        "weekend" => tr(lang, "Fim de semana", "Weekend"),
        "midweek" => tr(lang, "Meio de semana", "Midweek"),
        _ => "",
    };
    vm.week_loaded = week > 0;
    vm.week_title = if week > 0 {
        let base = format!(
            "{}{} {}/{}",
            if kind.is_empty() {
                String::new()
            } else {
                format!("{kind} · ")
            },
            tr(lang, "Semana", "Week"),
            week,
            m["year"].as_i64().unwrap_or(0)
        );
        base
    } else {
        tr(lang, "Nenhuma semana carregada", "No week loaded").into()
    };
    let startup = &d["startup"];
    let startup_text = match text_of(startup, "status").as_str() {
        "preparing" => {
            if lang == "en" {
                "Preparing the meeting…".to_string()
            } else {
                let message = text_of(startup, "message");
                if message.is_empty() {
                    "Preparando a reunião…".into()
                } else {
                    message
                }
            }
        }
        "error" => {
            if lang == "en" {
                "Could not prepare the meeting. Open the panel for details.".into()
            } else {
                let message = text_of(startup, "message");
                if message.is_empty() {
                    "Não consegui preparar a reunião. Abra o painel para detalhes.".into()
                } else {
                    message
                }
            }
        }
        _ => String::new(),
    };
    vm.week_detail = [
        text_of(m, "dateRange"),
        text_of(m, "publicationTitle"),
        text_of(m, "publicationPeriod"),
        startup_text,
    ]
    .into_iter()
    .filter(|part| !part.is_empty())
    .collect::<Vec<_>>()
    .join(" · ");
    vm.version = {
        let version = text_of(d, "version");
        if version.is_empty() {
            "—".into()
        } else {
            version
        }
    };
    vm.address = format!("127.0.0.1:{}", d["port"].as_u64().unwrap_or(port as u64));
    vm.uptime = uptime_text(d["uptimeSeconds"].as_u64().unwrap_or(0));
    let dl = &d["mediaDownload"];
    let dl_label = match text_of(dl, "status").as_str() {
        "idle" => tr(lang, "Parado", "Idle"),
        "running" => tr(lang, "Baixando", "Downloading"),
        "done" => tr(lang, "Concluído", "Done"),
        "error" => tr(lang, "Falhou", "Failed"),
        _ => "",
    };
    vm.downloads = if dl_label.is_empty() {
        "—".into()
    } else if text_of(dl, "status") == "running" && dl["percent"].is_number() {
        format!("{dl_label} · {}%", dl["percent"])
    } else {
        dl_label.into()
    };
    {
        let used = d["cacheBytes"].as_u64().unwrap_or(0);
        let max = d["cacheMaxBytes"].as_u64().unwrap_or(0);
        vm.cache_text = if max > 0 {
            format!("{} / {}", fmt_bytes(used), fmt_bytes(max))
        } else {
            fmt_bytes(used)
        };
        vm.cache_frac = if max > 0 {
            (used as f32 / max as f32).clamp(0.0, 1.0)
        } else {
            0.0
        };
    }
    vm.lan_desired = bool_of(d, "lanEnabled");
    vm.mdns_desired = bool_of(d, "mdnsEnabled");
    vm.lan_bound = bool_of(d, "lanBound");
    let (lan_msg, lan_btn, mdns_btn) = lan_texts(d, lang);
    vm.lan_msg = lan_msg;
    vm.lan_btn = lan_btn;
    vm.mdns_btn = mdns_btn;
    let (msg, btn, hint, supported, _enabled, active) = autostart_texts(d, lang, port);
    vm.autostart_msg = msg;
    vm.autostart_btn = btn;
    vm.autostart_hint = hint;
    vm.autostart_supported = supported;
    vm.autostart_on = active;
    vm.autostart_active = active;
    let obs = &d["obs"];
    let oc = &d["obsConfig"];
    vm.obs_msg = if !bool_of(obs, "enabled") {
        tr(lang, "Desligado.", "Off.").into()
    } else if bool_of(obs, "connected") {
        let scene = text_of(obs, "scene");
        if scene.is_empty() {
            tr(lang, "Conectado ao OBS.", "Connected to OBS.").into()
        } else if lang == "en" {
            format!("Connected to OBS · scene: {scene}.")
        } else {
            format!("Conectado ao OBS · cena: {scene}.")
        }
    } else {
        let error = text_of(obs, "error");
        if lang == "en" {
            "On, not connected: trying again…".into()
        } else if error.is_empty() {
            "Ligado, sem conexão: tentando…".into()
        } else {
            format!("Ligado, sem conexão: {error}")
        }
    };
    vm.obs_enabled = bool_of(oc, "enabled");
    vm.obs_host = text_of(oc, "host");
    vm.obs_port = oc["port"].as_u64().unwrap_or(4455).to_string();
    vm.obs_password_placeholder = if bool_of(oc, "passwordSet") {
        tr(lang, "senha guardada", "password saved").into()
    } else {
        tr(lang, "sem senha", "no password").into()
    };
    vm.obs_scene_cover = text_of(oc, "sceneCover");
    vm.obs_scene_part = text_of(oc, "scenePart");
    vm.obs_scene_hidden = text_of(oc, "sceneHidden");
    vm.update_channel = valid_channel(&text_of(d, "updateChannel")).to_string();
    let (visible, frac, text) = update_progress_vm(&d["updateProgress"], lang);
    vm.update_progress_visible = visible;
    vm.update_progress_frac = frac;
    vm.update_progress_text = text;
    vm.log_lines = d["logLines"]
        .as_array()
        .map(|lines| {
            lines
                .iter()
                .filter_map(|line| line.as_str().map(str::to_string))
                .collect()
        })
        .unwrap_or_default();
    vm
}

struct DeviceVm {
    id: String,
    name: String,
    badge: String,
    meta: String,
}

fn format_unix(unix: i64) -> String {
    jiff::Timestamp::from_second(unix)
        .map(|ts| {
            ts.to_zoned_datetime(jiff::tz::TimeZone::system())
                .strftime("%d/%m %H:%M")
                .to_string()
        })
        .unwrap_or_default()
}

fn parse_devices(d: &Value, lang: &str) -> Vec<DeviceVm> {
    d["devices"]
        .as_array()
        .map(|devices| {
            devices
                .iter()
                .map(|device| {
                    let name = text_of(device, "name");
                    let seen_raw = text_of(device, "lastSeenAt");
                    // ISO local do servidor: "2026-12-19T15:04:..." ->
                    // "19/12 15:04" sem depender de fuso de novo.
                    let seen = iso_seen_text(&seen_raw);
                    let expires = device["sessionExpiresAt"]
                        .as_i64()
                        .map(format_unix)
                        .unwrap_or_default();
                    let meta = [
                        if seen.is_empty() {
                            String::new()
                        } else {
                            format!("{} {seen}", tr(lang, "visto", "seen"))
                        },
                        if expires.is_empty() {
                            String::new()
                        } else {
                            format!("{} {expires}", tr(lang, "expira", "expires"))
                        },
                    ]
                    .into_iter()
                    .filter(|part| !part.is_empty())
                    .collect::<Vec<_>>()
                    .join(" · ");
                    DeviceVm {
                        id: text_of(device, "id"),
                        name: if name.is_empty() {
                            tr(lang, "Celular", "Phone").into()
                        } else {
                            name
                        },
                        badge: if text_of(device, "role") == "operate" {
                            tr(lang, "Operar", "Operate").into()
                        } else {
                            tr(lang, "Só ver", "View only").into()
                        },
                        meta,
                    }
                })
                .collect()
        })
        .unwrap_or_default()
}

// ---------------------------------------------------------------------------
// Reunião ao vivo (Fase 2): view-model do /api/state. Só leitura aqui —
// regra de reunião continua no servidor; a janela espelha e manda as
// mesmas ações do painel (/api/action, /api/timer).
// ---------------------------------------------------------------------------

struct MeetingVm {
    loaded: bool,
    overlay: String,
    on_air: bool,
    current: String,
    current_meta: String,
    next: String,
    next_meta: String,
    phase: String,
    progress: String,
    progress_frac: f32,
    selected_id: String,
    selected: String,
    can_next: bool,
    next_airs: bool,
    timer: String,
    timer_meta: String,
    timer_running: bool,
}

fn fmt_clock(seconds: i64) -> String {
    let seconds = seconds.max(0);
    if seconds >= 3600 {
        format!(
            "{}:{:02}:{:02}",
            seconds / 3600,
            seconds % 3600 / 60,
            seconds % 60
        )
    } else {
        format!("{}:{:02}", seconds / 60, seconds % 60)
    }
}

fn parse_meeting(state: &Value, lang: &str) -> MeetingVm {
    let meeting = &state["meeting"];
    let loaded = meeting.is_object();
    let program: Vec<&Value> = meeting["program"]
        .as_array()
        .map(|parts| parts.iter().filter(|part| part.is_object()).collect())
        .unwrap_or_default();
    let part_title = |id: &str| -> String {
        program
            .iter()
            .find(|part| text_of(part, "id") == id)
            .map(|part| text_of(part, "title"))
            .unwrap_or_default()
    };
    let timeline = &state["operation"]["timeline"];
    let schedule: Vec<&Value> = timeline["schedule"]
        .as_array()
        .map(|events| {
            events
                .iter()
                .filter(|event| event.is_object() && text_of(event, "kind") != "placeholder")
                .collect()
        })
        .unwrap_or_default();
    let event_title = |id: &str| -> String {
        if id.is_empty() {
            return String::new();
        }
        schedule
            .iter()
            .find(|event| text_of(event, "id") == id)
            .map(|event| text_of(event, "title"))
            .filter(|title| !title.trim().is_empty())
            .unwrap_or_else(|| part_title(id))
    };
    let overlay = &state["overlay"];
    let visible = bool_of(overlay, "visible");
    let mode = text_of(overlay, "mode");
    let speakers_on = overlay["activeSpeakerIndices"]
        .as_array()
        .map(|indices| !indices.is_empty())
        .unwrap_or(false);
    let on_air = visible || speakers_on;
    let overlay_label = if speakers_on && !visible {
        tr(lang, "Lower third no ar", "Lower third on air").to_string()
    } else if !visible {
        tr(lang, "Overlay oculto", "Overlay hidden").to_string()
    } else {
        match mode.as_str() {
            "cover" => tr(lang, "Capa no ar", "Cover on air").to_string(),
            "part" => tr(lang, "Parte no ar", "Part on air").to_string(),
            "timer" => tr(lang, "Temporizador no ar", "Timer on air").to_string(),
            "video" => {
                let title = text_of(&overlay["video"], "title");
                if title.trim().is_empty() {
                    tr(lang, "Mídia no ar", "Media on air").to_string()
                } else {
                    format!("{}: {title}", tr(lang, "Mídia no ar", "Media on air"))
                }
            }
            "qr" => tr(lang, "QR no ar", "QR on air").to_string(),
            _ => tr(lang, "No ar", "On air").to_string(),
        }
    };

    let active_id = text_of(timeline, "activeItemId");
    let selected_id = text_of(overlay, "selectedPartId");
    let selected_index = program
        .iter()
        .position(|part| text_of(part, "id") == selected_id);
    let selected = selected_index
        .map(|index| text_of(program[index], "title"))
        .unwrap_or_default();
    // Parte atual: a que a timeline está contando; sem timeline, a que
    // está no overlay; por último, a selecionada (pré-reunião).
    let current = [
        event_title(&active_id),
        part_title(&text_of(overlay, "activePartId")),
        selected.clone(),
    ]
    .into_iter()
    .find(|title| !title.trim().is_empty())
    .unwrap_or_else(|| tr(lang, "—", "—").to_string());
    let segment = timeline["segmentElapsedSeconds"].as_i64().unwrap_or(0);
    let phase_raw = text_of(timeline, "phase");
    let phase = match phase_raw.as_str() {
        "running" => tr(lang, "Contando", "Counting"),
        "media" => tr(lang, "Mídia", "Media"),
        "ready" => tr(lang, "Pronta no overlay", "Ready on overlay"),
        "waiting" => tr(lang, "Aguardando", "Waiting"),
        "paused" => tr(lang, "Pausada", "Paused"),
        _ => "",
    }
    .to_string();
    let current_meta = if matches!(phase_raw.as_str(), "running" | "media") && segment > 0 {
        format!(
            "{} {}",
            tr(lang, "nesta parte há", "on this part for"),
            fmt_clock(segment)
        )
    } else {
        String::new()
    };

    // Próxima: expected da timeline; sem ela, a seguinte à selecionada
    // no programa (é o que o nextCue do servidor prepara/põe no ar).
    let expected_id = text_of(timeline, "expectedItemId");
    let mut next = event_title(&expected_id);
    if next.trim().is_empty() {
        if let Some(index) = selected_index {
            if let Some(part) = program.get(index + 1) {
                next = text_of(part, "title");
            }
        }
    }
    if next.trim().is_empty() {
        next = tr(lang, "— (última parte)", "— (last part)").to_string();
    }
    let next_meta = schedule
        .iter()
        .find(|event| text_of(event, "id") == expected_id)
        .and_then(|event| event["durationSeconds"].as_i64())
        .filter(|seconds| *seconds > 0)
        .map(|seconds| format!("{} {}", tr(lang, "duração", "duration"), fmt_clock(seconds)))
        .unwrap_or_default();
    let can_next = loaded
        && selected_index
            .map(|index| index + 1 < program.len())
            .unwrap_or(!program.is_empty());
    let next_airs = text_of(&state["settings"], "nextCueBehavior") == "air";

    let completed = timeline["completedItemIds"]
        .as_array()
        .map(|ids| ids.len())
        .unwrap_or(0);
    let (progress, progress_frac) = if schedule.is_empty() {
        (String::new(), 0.0)
    } else {
        let done = completed.min(schedule.len());
        (
            if lang == "en" {
                format!("{done} of {} steps done", schedule.len())
            } else {
                format!("{done} de {} etapas concluídas", schedule.len())
            },
            done as f32 / schedule.len() as f32,
        )
    };

    let timer = &state["timer"];
    let timer_mode = text_of(timer, "displayMode");
    let timer_status = text_of(timer, "status");
    let timer_seconds = if timer_mode == "stopwatch" {
        timer["elapsedSeconds"].as_i64().unwrap_or(0)
    } else {
        timer["remainingSeconds"].as_i64().unwrap_or(0)
    };
    let timer_meta = {
        let mode_label = match timer_mode.as_str() {
            "stopwatch" => tr(lang, "Cronômetro", "Stopwatch"),
            "clock" => tr(lang, "Hora", "Clock"),
            _ => tr(lang, "Regressivo", "Countdown"),
        };
        let status_label = match timer_status.as_str() {
            "running" => tr(lang, "contando", "running"),
            "paused" => tr(lang, "pausado", "paused"),
            "waiting" => tr(lang, "aguardando", "waiting"),
            _ => tr(lang, "parado", "stopped"),
        };
        format!("{mode_label} · {status_label}")
    };

    MeetingVm {
        loaded,
        overlay: overlay_label,
        on_air,
        current,
        current_meta,
        next,
        next_meta,
        phase,
        progress,
        progress_frac,
        selected_id: if selected_index.is_some() {
            selected_id
        } else {
            String::new()
        },
        selected,
        can_next,
        next_airs,
        timer: fmt_clock(timer_seconds),
        timer_meta,
        timer_running: timer_status == "running",
    }
}

fn update_check_text(d: &Value, lang: &str) -> (String, bool) {
    if bool_of(d, "empty") {
        let message = text_of(d, "message");
        return (
            if message.is_empty() {
                tr(
                    lang,
                    "Nada disponível neste canal ainda.",
                    "Nothing available on this channel yet.",
                )
                .into()
            } else {
                message
            },
            false,
        );
    }
    if bool_of(d, "updateAvailable") {
        let latest = {
            let value = text_of(d, "latestVersion");
            if value.is_empty() {
                text_of(d, "currentVersion")
            } else {
                value
            }
        };
        let size = d["assetSize"]
            .as_f64()
            .filter(|bytes| *bytes > 0.0)
            .map(|bytes| format!(" · {:.1} MB", bytes / (1024.0 * 1024.0)))
            .unwrap_or_default();
        let date = {
            let text = iso_date_text(&text_of(d, "publishedAt"));
            if text.is_empty() {
                String::new()
            } else {
                format!(" · {text}")
            }
        };
        let alpha = if text_of(d, "source") == "alpha" {
            let sha: String = text_of(d, "sha").chars().take(7).collect();
            format!(" Alpha run {} · commit {sha} ·", d["runId"])
        } else {
            String::new()
        };
        let channel = text_of(d, "channel");
        let current = text_of(d, "currentVersion");
        let text = if lang == "en" {
            format!(
                "Version {latest} available ({channel}).{alpha}{date}{size} Current: {current}."
            )
        } else {
            format!("Versão {latest} disponível ({channel}).{alpha}{date}{size} Atual: {current}.")
        };
        (text, true)
    } else if bool_of(d, "staleCache") {
        (
            tr(
                lang,
                "Não consegui confirmar agora no GitHub (limite de consultas ou rede). Pela última consulta guardada não há atualização, mas pode ter build mais novo. Tente de novo daqui a pouco.",
                "Could not confirm with GitHub right now (rate limit or network). The last saved check shows no update, but a newer build may exist. Try again in a bit.",
            )
            .into(),
            false,
        )
    } else {
        let current = text_of(d, "currentVersion");
        let text = if text_of(d, "channel") == "alpha" {
            if lang == "en" {
                format!("Already on the latest Alpha build from main ({current}).")
            } else {
                format!("Já está no build Alpha mais recente da main ({current}).")
            }
        } else if lang == "en" {
            format!("Already on the latest version ({current}).")
        } else {
            format!("Já está na versão mais recente ({current}).")
        };
        (text, false)
    }
}

// ---------------------------------------------------------------------------
// Preferências por aparelho (storage/runtime, como o tema já fazia)
// ---------------------------------------------------------------------------

#[derive(Clone)]
struct Prefs {
    theme: String,
    lang_choice: Option<String>,
    font: String,
    /// Aviso único "fechar continua na bandeja" já aceito.
    tray_notice_seen: bool,
}

fn prefs_path(root: &std::path::Path) -> std::path::PathBuf {
    root.join("storage/runtime/native-prefs.txt")
}

fn load_prefs(root: &std::path::Path) -> Prefs {
    let mut prefs = Prefs {
        theme: "system".into(),
        lang_choice: None,
        font: "normal".into(),
        tray_notice_seen: false,
    };
    // Migração: o tema morava sozinho em native-theme.txt.
    if let Ok(saved) = std::fs::read_to_string(root.join("storage/runtime/native-theme.txt")) {
        let saved = saved.trim();
        if ["system", "light", "dark"].contains(&saved) {
            prefs.theme = saved.into();
        }
    }
    if let Ok(raw) = std::fs::read_to_string(prefs_path(root)) {
        for line in raw.lines() {
            if let Some((key, value)) = line.split_once('=') {
                let value = value.trim();
                match key.trim() {
                    "theme" if ["system", "light", "dark"].contains(&value) => {
                        prefs.theme = value.into()
                    }
                    "lang" if ["pt", "en"].contains(&value) => {
                        prefs.lang_choice = Some(value.into())
                    }
                    "font" if ["small", "normal", "large"].contains(&value) => {
                        prefs.font = value.into()
                    }
                    "tray_notice" if value == "1" => prefs.tray_notice_seen = true,
                    _ => {}
                }
            }
        }
    }
    // Env força p/ teste/print (não persiste).
    if let Ok(value) = std::env::var("MEETINGPANEL_NATIVE_THEME") {
        if ["system", "light", "dark"].contains(&value.trim()) {
            prefs.theme = value.trim().into();
        }
    }
    if let Ok(value) = std::env::var("MEETINGPANEL_NATIVE_LANG") {
        if ["pt", "en"].contains(&value.trim()) {
            prefs.lang_choice = Some(value.trim().into());
        }
    }
    if let Ok(value) = std::env::var("MEETINGPANEL_NATIVE_FONT") {
        if ["small", "normal", "large"].contains(&value.trim()) {
            prefs.font = value.trim().into();
        }
    }
    prefs
}

fn save_prefs(root: &std::path::Path, prefs: &Prefs) {
    let path = prefs_path(root);
    if let Some(dir) = path.parent() {
        let _ = std::fs::create_dir_all(dir);
    }
    let mut raw = format!("theme={}\nfont={}\n", prefs.theme, prefs.font);
    if let Some(lang) = &prefs.lang_choice {
        raw.push_str(&format!("lang={lang}\n"));
    }
    if prefs.tray_notice_seen {
        raw.push_str("tray_notice=1\n");
    }
    let _ = std::fs::write(path, raw);
}

// ---------------------------------------------------------------------------
// QR + clipboard (sem crate de clipboard: comando do SO)
// ---------------------------------------------------------------------------

/// Matriz do QR (módulos escuros) com zona de silêncio de 4 módulos,
/// nível M como o vendor JS do /app. `qrcode` é a única crate nova:
/// encoder pequeno e popular, MIT OR Apache-2.0, atrás da feature
/// `native`, sem as features de imagem/svg (pixels são nossos).
fn qr_modules(url: &str) -> Option<(usize, Vec<bool>)> {
    if url.trim().is_empty() {
        return None;
    }
    let code =
        qrcode::QrCode::with_error_correction_level(url.as_bytes(), qrcode::EcLevel::M).ok()?;
    let width = code.width();
    let colors = code.to_colors();
    let quiet = 4usize;
    let total = width + quiet * 2;
    let mut modules = vec![false; total * total];
    for y in 0..width {
        for x in 0..width {
            if colors[y * width + x] == qrcode::Color::Dark {
                modules[(y + quiet) * total + (x + quiet)] = true;
            }
        }
    }
    Some((total, modules))
}

fn qr_image(total: usize, modules: &[bool]) -> slint::Image {
    // Escala inteira p/ módulos nítidos (image-rendering: pixelated).
    let scale = (392 / total.max(1)).max(1);
    let size = (total * scale) as u32;
    let mut buffer = slint::SharedPixelBuffer::<slint::Rgba8Pixel>::new(size, size);
    let pixels = buffer.make_mut_slice();
    for (index, pixel) in pixels.iter_mut().enumerate() {
        let x = (index as u32 % size) as usize / scale;
        let y = (index as u32 / size) as usize / scale;
        let dark = modules.get(y * total + x).copied().unwrap_or(false);
        let value = if dark { 0x1a } else { 0xff };
        *pixel = slint::Rgba8Pixel {
            r: value,
            g: value,
            b: value,
            a: 0xff,
        };
    }
    slint::Image::from_rgba8(buffer)
}

fn copy_to_clipboard(text: &str) -> bool {
    use std::io::Write as _;
    let candidates: &[(&str, &[&str])] = if cfg!(windows) {
        &[("clip", &[])]
    } else if cfg!(target_os = "macos") {
        &[("pbcopy", &[])]
    } else {
        &[
            ("wl-copy", &[]),
            ("xclip", &["-selection", "clipboard"]),
            ("xsel", &["--clipboard", "--input"]),
        ]
    };
    for (program, args) in candidates {
        let Ok(mut child) = std::process::Command::new(program)
            .args(*args)
            .stdin(std::process::Stdio::piped())
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .spawn()
        else {
            continue;
        };
        let wrote = child
            .stdin
            .take()
            .map(|mut stdin| stdin.write_all(text.as_bytes()).is_ok())
            .unwrap_or(false);
        // wl-copy/xclip ficam residentes segurando a seleção: não
        // esperar o processo, só confirmar que subiu e recebeu.
        if wrote {
            std::thread::spawn(move || {
                let _ = child.wait();
            });
            return true;
        }
        let _ = child.kill();
        let _ = child.wait();
    }
    false
}

// ---------------------------------------------------------------------------
// Thread de comandos serializada
// ---------------------------------------------------------------------------

const STATE_STARTING: u8 = 0;
const STATE_RUNNING: u8 = 1;
const STATE_RESTARTING: u8 = 2;
const STATE_STOPPED: u8 = 3;
const STATE_ERROR: u8 = 4;
const STATE_HANDOFF: u8 = 5;

// Single-flight por tipo de ação: clique repetido (janela + bandeja,
// duplo clique antes do busy pousar) é descartado na entrada, nunca
// enfileira N restarts/shutdowns/tokens QR válidos invisíveis.
const INFLIGHT_SUPERVISOR: u32 = 1 << 0;
const INFLIGHT_PAIR: u32 = 1 << 1;
const INFLIGHT_UPDATE: u32 = 1 << 2;
const INFLIGHT_OBS: u32 = 1 << 3;
const INFLIGHT_LAN: u32 = 1 << 4;
const INFLIGHT_AUTOSTART: u32 = 1 << 5;
const INFLIGHT_STORAGE: u32 = 1 << 6;
const INFLIGHT_MEETING: u32 = 1 << 7;

/// Erro de ação que o poll seguinte não pode apagar: fica até a
/// próxima ação do mesmo tipo dar certo (ou o servidor reiniciar).
#[derive(Default)]
struct StickyMsgs {
    lan: Option<String>,
    autostart: Option<String>,
    obs: Option<String>,
}

struct Shared {
    generation: AtomicU64,
    state: AtomicU8,
    lang: Mutex<String>,
    lang_choice: Mutex<Option<String>>,
    autostart_active: Mutex<bool>,
    inflight: AtomicU32,
    sticky: Mutex<StickyMsgs>,
}

impl Shared {
    fn lang(&self) -> String {
        self.lang
            .lock()
            .map(|lang| lang.clone())
            .unwrap_or_else(|_| "pt".into())
    }
    fn bump(&self) -> u64 {
        self.generation.fetch_add(1, Ordering::SeqCst) + 1
    }
    /// `true` se ganhou o direito de enfileirar; duplicado = `false`.
    fn claim(&self, bit: u32) -> bool {
        bit == 0 || self.inflight.fetch_or(bit, Ordering::SeqCst) & bit == 0
    }
    fn release(&self, bit: u32) {
        self.inflight.fetch_and(!bit, Ordering::SeqCst);
    }
    fn set_sticky(&self, field: &str, message: String) {
        if let Ok(mut sticky) = self.sticky.lock() {
            match field {
                "lan" => sticky.lan = Some(message),
                "autostart" => sticky.autostart = Some(message),
                _ => sticky.obs = Some(message),
            }
        }
    }
    fn clear_sticky(&self, field: &str) {
        if let Ok(mut sticky) = self.sticky.lock() {
            match field {
                "lan" => sticky.lan = None,
                "autostart" => sticky.autostart = None,
                _ => sticky.obs = None,
            }
        }
    }
    fn clear_all_sticky(&self) {
        if let Ok(mut sticky) = self.sticky.lock() {
            *sticky = StickyMsgs::default();
        }
    }
    fn sticky(&self, field: &str) -> Option<String> {
        self.sticky.lock().ok().and_then(|sticky| match field {
            "lan" => sticky.lan.clone(),
            "autostart" => sticky.autostart.clone(),
            _ => sticky.obs.clone(),
        })
    }
}

fn state_of(status: &Status) -> u8 {
    match status {
        Status::Starting => STATE_STARTING,
        Status::Running { .. } => STATE_RUNNING,
        Status::Restarting => STATE_RESTARTING,
        Status::Stopped => STATE_STOPPED,
        Status::Error(_) => STATE_ERROR,
        Status::HandedOff { .. } => STATE_HANDOFF,
    }
}

fn status_kind(state: u8) -> &'static str {
    match state {
        STATE_RUNNING => "running",
        STATE_RESTARTING => "restarting",
        STATE_STOPPED => "stopped",
        STATE_ERROR => "error",
        STATE_HANDOFF => "handoff",
        _ => "starting",
    }
}

fn status_label(lang: &str, status: &Status) -> String {
    match status {
        Status::Starting => tr(lang, "Servidor iniciando…", "Server starting…").into(),
        Status::Running { version } => {
            if lang == "en" {
                format!("Server running (v{version})")
            } else {
                format!("Servidor no ar (v{version})")
            }
        }
        Status::Restarting => tr(lang, "Reiniciando o servidor…", "Restarting the server…").into(),
        Status::HandedOff { version } => {
            if lang == "en" {
                format!("Update v{version} taking over; Meeting Panel reopens on its own in the new version…")
            } else {
                format!("Atualização v{version} assumindo; o Meeting Panel reabre sozinho na nova versão…")
            }
        }
        Status::Stopped => tr(lang, "Servidor parado", "Server stopped").into(),
        Status::Error(message) => format!("{}: {message}", tr(lang, "Erro", "Error")),
    }
}

fn seal_label(lang: &str, state: u8, port: u16) -> String {
    match state {
        STATE_RUNNING => format!("{} 127.0.0.1:{port}", tr(lang, "Rodando em", "Running at")),
        STATE_RESTARTING => tr(lang, "Reiniciando…", "Restarting…").into(),
        STATE_STOPPED => tr(lang, "Parado", "Stopped").into(),
        STATE_ERROR => tr(lang, "Erro", "Error").into(),
        STATE_HANDOFF => tr(lang, "Atualizando…", "Updating…").into(),
        _ => tr(lang, "Iniciando…", "Starting…").into(),
    }
}

enum Action {
    Lan(bool),
    Mdns(bool),
    PairToken {
        role: String,
    },
    Revoke {
        id: String,
    },
    CheckUpdate,
    ApplyUpdate,
    SetChannel(String),
    Autostart(bool),
    ObsSave {
        enabled: bool,
        host: String,
        port: u16,
        scene_cover: String,
        scene_part: String,
        scene_hidden: String,
        password: String,
    },
    ObsClearPassword,
    ObsScenes,
    BackupNow,
    PruneCache,
    CopyDiagnostics,
    /// Controle de reunião: nome validado contra a lista fechada
    /// em run_action (cover/hide/part/nextCue/timer-*).
    Meeting(String),
}

impl Action {
    fn inflight_bit(&self) -> u32 {
        match self {
            Action::Lan(_) | Action::Mdns(_) => INFLIGHT_LAN,
            Action::PairToken { .. } => INFLIGHT_PAIR,
            Action::CheckUpdate | Action::ApplyUpdate | Action::SetChannel(_) => INFLIGHT_UPDATE,
            Action::Autostart(_) => INFLIGHT_AUTOSTART,
            Action::BackupNow | Action::PruneCache | Action::CopyDiagnostics => INFLIGHT_STORAGE,
            Action::Meeting(_) => INFLIGHT_MEETING,
            Action::ObsSave { .. } | Action::ObsClearPassword => INFLIGHT_OBS,
            // Revogar (idempotente por aparelho) e cenas (ajuda de
            // fundo) não bloqueiam as demais ações.
            Action::Revoke { .. } | Action::ObsScenes => 0,
        }
    }
}

enum Command {
    Start,
    Restart,
    Shutdown,
    PollStatus { generation: u64 },
    PollDevices { generation: u64 },
    PollMeeting { generation: u64 },
    Action { generation: u64, action: Action },
}

impl Command {
    fn is_poll(&self) -> bool {
        matches!(
            self,
            Command::PollStatus { .. } | Command::PollDevices { .. } | Command::PollMeeting { .. }
        )
    }
}

struct Worker {
    port: u16,
    root: std::path::PathBuf,
    supervisor: Arc<Mutex<Supervisor>>,
    shared: Arc<Shared>,
    weak: slint::Weak<AppWindow>,
    tray: Option<slint::Weak<Tray>>,
}

/// QR/URL/contagem somem juntos em qualquer transição para fora de
/// Running: código velho na tela de um servidor parado/alheio é
/// convite a parear no lugar errado.
fn clear_qr(app: &AppWindow) {
    app.set_has_qr(false);
    app.set_qr_expired(false);
    app.set_pair_url(SharedString::from(""));
    app.set_pair_msg(SharedString::from(""));
    app.set_pair_expiry_frac(1.0);
    PAIR_COUNTDOWN.with(|cell| *cell.borrow_mut() = None);
}

impl Worker {
    fn apply_supervisor_status(&self, status: &Status, generation: u64) {
        if self.shared.generation.load(Ordering::SeqCst) != generation {
            return; // geração velha não muta estado compartilhado
        }
        let state = state_of(status);
        self.shared.state.store(state, Ordering::SeqCst);
        let lang = self.shared.lang();
        let kind = status_kind(state).to_string();
        let label = if state == STATE_RUNNING {
            String::new()
        } else {
            status_label(&lang, status)
        };
        let seal = seal_label(&lang, state, self.port);
        let error = matches!(status, Status::Error(_) | Status::HandedOff { .. });
        let tray = self.tray.clone();
        let shared = self.shared.clone();
        let _ = self.weak.upgrade_in_event_loop(move |app| {
            if shared.generation.load(Ordering::SeqCst) != generation {
                return;
            }
            app.set_status_kind(SharedString::from(kind));
            app.set_status_text(SharedString::from(label));
            app.set_seal_text(SharedString::from(seal));
            if state != STATE_RUNNING {
                app.set_air_kind(SharedString::from(""));
                app.set_air_text(SharedString::from(""));
                app.set_meet_loaded(false);
                app.set_meet_on_air(false);
                clear_qr(&app);
            }
            if let Some(tray) = tray.as_ref().and_then(|t| t.upgrade()) {
                tray.set_icon_image(tray_icon(error));
            }
        });
    }

    fn set_busy(&self, busy: bool) {
        let _ = self.weak.upgrade_in_event_loop(move |app| {
            app.set_busy(busy);
            if !busy {
                app.set_confirm_restart(false);
            }
        });
    }

    fn set_action_busy(&self, value: &str) {
        let value = value.to_string();
        let _ = self.weak.upgrade_in_event_loop(move |app| {
            app.set_action_busy(SharedString::from(value));
        });
    }

    /// Barra de progresso da atualização (frac -1 = indeterminado).
    fn set_update_progress(&self, generation: u64, visible: bool, frac: f32, text: String) {
        self.message(generation, move |app| {
            app.set_update_progress_visible(visible);
            app.set_update_progress_frac(frac);
            app.set_update_progress_text(SharedString::from(text));
        });
    }

    /// Durante o apply o worker fica bloqueado no POST (até 600 s) e
    /// os polls enfileirados não rodam: uma thread curta lê
    /// `updateProgress` do /api/app/status a cada 500 ms e alimenta a
    /// barra com o progresso real. A identidade já foi provada pelo
    /// guard_running antes do POST; aqui é só leitura em 127.0.0.1.
    /// Para quando `stop` liga (apply retornou) ou a geração muda.
    fn spawn_update_progress_poller(&self, generation: u64, lang: &str) -> Arc<AtomicBool> {
        let stop = Arc::new(AtomicBool::new(false));
        let stop_thread = stop.clone();
        let shared = self.shared.clone();
        let weak = self.weak.clone();
        let port = self.port;
        let lang = lang.to_string();
        std::thread::spawn(move || {
            while !stop_thread.load(Ordering::SeqCst)
                && shared.generation.load(Ordering::SeqCst) == generation
            {
                if let Ok(response) = native_client::request(
                    port,
                    "GET",
                    "/api/app/status",
                    None,
                    Duration::from_secs(5),
                ) {
                    if response.ok() {
                        let (visible, frac, text) =
                            update_progress_vm(&response.json["updateProgress"], &lang);
                        if visible {
                            let shared = shared.clone();
                            let stop = stop_thread.clone();
                            let _ = weak.upgrade_in_event_loop(move |app| {
                                // Apply já voltou (stop): progresso
                                // velho não ressuscita a barra.
                                if stop.load(Ordering::SeqCst)
                                    || shared.generation.load(Ordering::SeqCst) != generation
                                {
                                    return;
                                }
                                app.set_update_progress_visible(true);
                                app.set_update_progress_frac(frac);
                                app.set_update_progress_text(SharedString::from(text));
                            });
                        }
                    }
                }
                // Dorme em fatias para parar logo após o apply voltar.
                for _ in 0..5 {
                    if stop_thread.load(Ordering::SeqCst) {
                        break;
                    }
                    std::thread::sleep(Duration::from_millis(100));
                }
            }
        });
        stop
    }

    /// Identidade antes de operar: filho nosso vivo + prova do
    /// segredo no health (supervisor::identity). Servidor alheio,
    /// atualizado ou fora do ar nunca recebe ação/senha/token.
    fn guard_running(&self, lang: &str) -> Result<(), String> {
        match self.shared.state.load(Ordering::SeqCst) {
            STATE_RUNNING => {}
            STATE_HANDOFF => {
                return Err(tr(lang,
                    "A atualização está assumindo e o Meeting Panel reabre sozinho; aguarde. Nada foi enviado ao outro servidor.",
                    "The update is taking over and Meeting Panel reopens on its own; please wait. Nothing was sent to the other server.")
                    .into())
            }
            _ => {
                return Err(tr(lang,
                    "O servidor não está no ar. Inicie o servidor e tente de novo.",
                    "The server is not running. Start the server and try again.")
                    .into())
            }
        }
        let identity = {
            let mut guard = match self.supervisor.lock() {
                Ok(guard) => guard,
                Err(poisoned) => poisoned.into_inner(),
            };
            guard.identity()
        };
        match identity {
            Identity::Ours => Ok(()),
            Identity::Foreign(Some(version)) => Err(if lang == "en" {
                format!("Another Meeting Panel (v{version}) answered on this port without our identity proof; nothing was sent to it.")
            } else {
                format!("Outro Meeting Panel (v{version}) respondeu nesta porta sem a nossa prova de identidade; nada foi enviado para ele.")
            }),
            Identity::Foreign(None) | Identity::ChildDead => Err(tr(lang,
                "O servidor nosso não está mais no ar; nada foi enviado a quem respondeu na porta.",
                "Our server is no longer running; nothing was sent to whoever answered on the port.")
                .into()),
            Identity::NoAnswer => Err(tr(
                lang,
                "O servidor não respondeu ao handshake; tente de novo.",
                "The server did not answer the handshake; try again.",
            )
            .into()),
        }
    }

    fn api(
        &self,
        method: &str,
        path: &str,
        body: Option<&Value>,
        timeout: Duration,
        lang: &str,
    ) -> Result<Value, String> {
        let response =
            native_client::request(self.port, method, path, body, timeout).map_err(|message| {
                // Erro interno (requisição/resposta inválida, bloco
                // 19) não é "servidor não respondeu": mascarar isso
                // escondeu o check de update quebrado por semanas.
                if message.starts_with("requisição interna") || message.starts_with("resposta") {
                    message
                } else {
                    tr(
                        lang,
                        "Servidor não respondeu — tentando de novo…",
                        "Server did not respond — trying again…",
                    )
                    .to_string()
                }
            })?;
        if response.ok() {
            Ok(response.json)
        } else {
            Err(response.error_message().unwrap_or_else(|| {
                if lang == "en" {
                    format!("The server refused the action (HTTP {}).", response.status)
                } else {
                    format!("O servidor recusou a ação (HTTP {}).", response.status)
                }
            }))
        }
    }

    fn poll_status(&self, generation: u64) {
        if self.shared.state.load(Ordering::SeqCst) != STATE_RUNNING {
            return;
        }
        let lang = self.shared.lang();
        let result = self.guard_running(&lang).and_then(|()| {
            self.api(
                "GET",
                "/api/app/status",
                None,
                Duration::from_secs(5),
                &lang,
            )
        });
        match result {
            Ok(data) => {
                // Idioma sem escolha segue o PC (sourceLanguage).
                let source = text_of(&data, "sourceLanguage");
                let follows_pc = self
                    .shared
                    .lang_choice
                    .lock()
                    .map(|choice| choice.is_none())
                    .unwrap_or(false);
                if follows_pc
                    && ["pt", "en"].contains(&source.as_str())
                    && source != lang
                    && self.shared.generation.load(Ordering::SeqCst) == generation
                {
                    // Só muta o idioma compartilhado com a geração
                    // ainda válida; evento velho não troca o idioma.
                    if let Ok(mut current) = self.shared.lang.lock() {
                        *current = source.clone();
                    }
                    let vm = parse_status(&data, &source, self.port);
                    self.apply_status_vm(generation, vm, Some(source));
                    return;
                }
                let vm = parse_status(&data, &lang, self.port);
                self.apply_status_vm(generation, vm, None);
            }
            Err(message) => {
                let shared = self.shared.clone();
                let _ = self.weak.upgrade_in_event_loop(move |app| {
                    if shared.generation.load(Ordering::SeqCst) != generation {
                        return;
                    }
                    app.set_api_error(true);
                    app.set_status_text(SharedString::from(message));
                    app.set_updated_text(SharedString::from(""));
                });
            }
        }
    }

    fn apply_status_vm(&self, generation: u64, vm: StatusVm, new_lang: Option<String>) {
        let shared = self.shared.clone();
        let _ = self.weak.upgrade_in_event_loop(move |app| {
            if shared.generation.load(Ordering::SeqCst) != generation {
                return; // evento velho (restart/handoff no meio)
            }
            // Shared só depois do check de geração (acima).
            if let Ok(mut active) = shared.autostart_active.lock() {
                *active = vm.autostart_active;
            }
            if let Some(lang) = &new_lang {
                app.set_lang(SharedString::from(lang.as_str()));
                apply_texts(&app, lang);
            }
            app.set_api_error(false);
            app.set_seal_text(SharedString::from(vm.seal));
            app.set_air_text(SharedString::from(vm.air_text));
            app.set_air_kind(SharedString::from(vm.air_kind));
            app.set_profile_name(SharedString::from(vm.profile_name));
            app.set_profile_color(profile_color(&vm.profile_color));
            app.set_week_title(SharedString::from(vm.week_title));
            app.set_week_loaded(vm.week_loaded);
            app.set_week_detail(SharedString::from(vm.week_detail));
            app.set_version(SharedString::from(vm.version));
            app.set_address(SharedString::from(vm.address));
            app.set_uptime(SharedString::from(vm.uptime));
            app.set_downloads(SharedString::from(vm.downloads));
            app.set_cache_text(SharedString::from(vm.cache_text));
            app.set_cache_frac(vm.cache_frac);
            let lang = app.get_lang().to_string();
            app.set_updated_text(SharedString::from(tr(
                &lang,
                "atualizado agora",
                "updated just now",
            )));
            app.set_lan_desired(vm.lan_desired);
            app.set_mdns_desired(vm.mdns_desired);
            app.set_lan_bound(vm.lan_bound);
            // Erro de ação recente vence o texto do poll.
            app.set_lan_msg(SharedString::from(
                shared.sticky("lan").unwrap_or(vm.lan_msg),
            ));
            app.set_lan_btn(SharedString::from(vm.lan_btn));
            app.set_mdns_btn(SharedString::from(vm.mdns_btn));
            app.set_autostart_msg(SharedString::from(
                shared.sticky("autostart").unwrap_or(vm.autostart_msg),
            ));
            app.set_autostart_btn(SharedString::from(vm.autostart_btn));
            app.set_autostart_hint(SharedString::from(vm.autostart_hint));
            // Progresso real do servidor manda; sem fase ativa, só
            // esconde fora de uma ação de update local (consultar/
            // trocar canal mostram indeterminado próprio).
            if vm.update_progress_visible {
                app.set_update_progress_visible(true);
                app.set_update_progress_frac(vm.update_progress_frac);
                app.set_update_progress_text(SharedString::from(vm.update_progress_text));
            } else if app.get_action_busy() != "update" {
                app.set_update_progress_visible(false);
                app.set_update_progress_frac(-1.0);
                app.set_update_progress_text(SharedString::from(""));
            }
            if app.get_action_busy() != "update"
                && app.get_update_channel().as_str() != vm.update_channel
            {
                // Canal trocado (aqui ou no painel): resultado de
                // verificação do canal antigo não vale mais.
                app.set_update_channel(SharedString::from(vm.update_channel.as_str()));
                app.set_update_msg(SharedString::from(""));
                app.set_update_available(false);
            }
            app.set_autostart_supported(vm.autostart_supported);
            app.set_autostart_on(vm.autostart_on);
            app.set_obs_msg(SharedString::from(
                shared.sticky("obs").unwrap_or(vm.obs_msg),
            ));
            // Não sobrescreve edição em andamento (como o app.html não
            // sobrescreve o campo focado).
            if !app.get_obs_dirty() && app.get_action_busy() != "obs" {
                app.set_obs_enabled(vm.obs_enabled);
                app.set_obs_host(SharedString::from(vm.obs_host));
                app.set_obs_port(SharedString::from(vm.obs_port));
                app.set_obs_password_placeholder(SharedString::from(vm.obs_password_placeholder));
                app.set_obs_scene_cover(SharedString::from(vm.obs_scene_cover));
                app.set_obs_scene_part(SharedString::from(vm.obs_scene_part));
                app.set_obs_scene_hidden(SharedString::from(vm.obs_scene_hidden));
            }
            let lines: Vec<SharedString> =
                vm.log_lines.into_iter().map(SharedString::from).collect();
            app.set_log_lines(ModelRc::new(VecModel::from(lines)));
        });
    }

    fn poll_devices(&self, generation: u64) {
        if self.shared.state.load(Ordering::SeqCst) != STATE_RUNNING {
            return;
        }
        let lang = self.shared.lang();
        let Ok(data) = self.guard_running(&lang).and_then(|()| {
            self.api(
                "GET",
                "/api/pair/devices",
                None,
                Duration::from_secs(5),
                &lang,
            )
        }) else {
            return; // o poll de status já reporta servidor morto
        };
        let devices = parse_devices(&data, &lang);
        let shared = self.shared.clone();
        let _ = self.weak.upgrade_in_event_loop(move |app| {
            if shared.generation.load(Ordering::SeqCst) != generation {
                return;
            }
            app.set_devices_empty(devices.is_empty());
            app.set_clients_text(SharedString::from(devices.len().to_string()));
            let items: Vec<DeviceItem> = devices
                .into_iter()
                .map(|device| DeviceItem {
                    id: SharedString::from(device.id),
                    name: SharedString::from(device.name),
                    badge: SharedString::from(device.badge),
                    meta: SharedString::from(device.meta),
                })
                .collect();
            app.set_devices(ModelRc::new(VecModel::from(items)));
        });
    }

    /// Mensagem de ação com geração: resultado de antes de um
    /// restart/shutdown/handoff não pousa sobre o estado novo.
    fn message(&self, generation: u64, apply: impl FnOnce(&AppWindow) + Send + 'static) {
        let shared = self.shared.clone();
        let _ = self.weak.upgrade_in_event_loop(move |app| {
            if shared.generation.load(Ordering::SeqCst) == generation {
                apply(&app);
            }
        });
    }

    /// Espelho ao vivo da reunião: poll de 1 s só com a aba Reunião
    /// visível (SSE fica p/ quando o cliente nativo compartilhar com
    /// o remote; polling do /api/state é o fallback documentado).
    fn poll_meeting(&self, generation: u64) {
        if self.shared.state.load(Ordering::SeqCst) != STATE_RUNNING {
            return;
        }
        let lang = self.shared.lang();
        let Ok(data) = self
            .guard_running(&lang)
            .and_then(|()| self.api("GET", "/api/state", None, Duration::from_secs(5), &lang))
        else {
            return; // o poll de status já reporta servidor morto
        };
        // /api/state devolve o estado direto (sem envelope ok/state).
        let state = if data["state"].is_object() {
            data["state"].clone()
        } else {
            data
        };
        let vm = parse_meeting(&state, &lang);
        let shared = self.shared.clone();
        let _ = self.weak.upgrade_in_event_loop(move |app| {
            if shared.generation.load(Ordering::SeqCst) != generation {
                return;
            }
            app.set_meet_loaded(vm.loaded);
            app.set_meet_overlay(SharedString::from(vm.overlay));
            app.set_meet_on_air(vm.on_air);
            app.set_meet_current(SharedString::from(vm.current));
            app.set_meet_current_meta(SharedString::from(vm.current_meta));
            app.set_meet_next(SharedString::from(vm.next));
            app.set_meet_next_meta(SharedString::from(vm.next_meta));
            app.set_meet_phase(SharedString::from(vm.phase));
            app.set_meet_progress(SharedString::from(vm.progress));
            app.set_meet_progress_frac(vm.progress_frac);
            app.set_meet_selected(SharedString::from(vm.selected));
            app.set_meet_has_selected(!vm.selected_id.is_empty());
            app.set_meet_can_next(vm.can_next);
            app.set_meet_next_airs(vm.next_airs);
            app.set_meet_timer(SharedString::from(vm.timer));
            app.set_meet_timer_meta(SharedString::from(vm.timer_meta));
            app.set_meet_timer_running(vm.timer_running);
        });
    }

    fn run_action(&self, action: Action, generation: u64) {
        let lang = self.shared.lang();
        let quick = Duration::from_secs(10);
        match action {
            Action::Meeting(command) => {
                // Lista fechada: a UI só manda estes nomes; qualquer
                // outro é recusado aqui, sem tocar o servidor.
                let (path, body) = match command.as_str() {
                    "cover" | "hide" | "part" | "nextCue" => {
                        ("/api/action", json!({ "action": command }))
                    }
                    "timer-start" => ("/api/timer", json!({ "action": "start" })),
                    "timer-pause" => ("/api/timer", json!({ "action": "pause" })),
                    "timer-reset" => ("/api/timer", json!({ "action": "reset" })),
                    "timer-adjust:-60" => {
                        ("/api/timer", json!({ "action": "adjust", "value": -60 }))
                    }
                    "timer-adjust:60" => ("/api/timer", json!({ "action": "adjust", "value": 60 })),
                    _ => return,
                };
                self.set_action_busy("meeting");
                let result = self
                    .guard_running(&lang)
                    .and_then(|()| self.api("POST", path, Some(&body), quick, &lang));
                match result {
                    Ok(_) => {
                        self.message(generation, |app| app.set_meet_msg(SharedString::from("")));
                    }
                    Err(message) => {
                        // Erro fica na aba até a próxima ação dar certo;
                        // o poll de 1 s não apaga (não mexe em meet-msg).
                        self.message(generation, move |app| {
                            app.set_meet_msg(SharedString::from(message))
                        });
                    }
                }
                self.set_action_busy("");
                self.poll_meeting(self.shared.generation.load(Ordering::SeqCst));
            }
            Action::Lan(enabled) => {
                self.set_action_busy("lan");
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "POST",
                        "/api/settings",
                        Some(&json!({"settings": {"lanEnabled": enabled}})),
                        quick,
                        &lang,
                    )
                });
                match result {
                    Ok(_) => self.shared.clear_sticky("lan"),
                    Err(message) => {
                        self.shared.set_sticky("lan", message.clone());
                        self.message(generation, move |app| {
                            app.set_lan_msg(SharedString::from(message))
                        });
                    }
                }
                self.set_action_busy("");
                self.poll_status(self.shared.generation.load(Ordering::SeqCst));
            }
            Action::Mdns(enabled) => {
                self.set_action_busy("mdns");
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "POST",
                        "/api/settings",
                        Some(&json!({"settings": {"mdnsEnabled": enabled}})),
                        quick,
                        &lang,
                    )
                });
                match result {
                    Ok(_) => self.shared.clear_sticky("lan"),
                    Err(message) => {
                        self.shared.set_sticky("lan", message.clone());
                        self.message(generation, move |app| {
                            app.set_lan_msg(SharedString::from(message))
                        });
                    }
                }
                self.set_action_busy("");
                self.poll_status(self.shared.generation.load(Ordering::SeqCst));
            }
            Action::PairToken { role } => {
                self.set_action_busy("pair");
                let generating = tr(&lang, "Gerando código…", "Generating code…").to_string();
                self.message(generation, move |app| {
                    app.set_pair_msg(SharedString::from(generating))
                });
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "POST",
                        "/api/pair/token",
                        Some(&json!({"role": role})),
                        quick,
                        &lang,
                    )
                });
                match result {
                    Ok(data) => {
                        // url = deep link do QR (abre o app); browserUrl =
                        // link http exibido/copiado (fallback navegador).
                        let url = text_of(&data, "url");
                        let browser_url = {
                            let b = text_of(&data, "browserUrl");
                            if b.trim().is_empty() {
                                url.clone()
                            } else {
                                b
                            }
                        };
                        if url.trim().is_empty() {
                            let message = tr(
                                &lang,
                                "O servidor não devolveu o endereço de pareamento; tente de novo.",
                                "The server did not return the pairing address; try again.",
                            )
                            .to_string();
                            self.message(generation, move |app| {
                                clear_qr(app);
                                app.set_pair_msg(SharedString::from(message));
                            });
                            self.set_action_busy("");
                            return;
                        }
                        let role = text_of(&data, "role");
                        let expires = data["expiresInSeconds"].as_u64().unwrap_or(300);
                        match qr_modules(&url) {
                            Some((total, modules)) => {
                                self.message(generation, move |app| {
                                    app.set_qr_image(qr_image(total, &modules));
                                    app.set_has_qr(true);
                                    app.set_qr_expired(false);
                                    app.set_pair_url(SharedString::from(browser_url));
                                    // Contagem regressiva mora na UI
                                    // (timer de 1 s lê estes campos).
                                    app.set_pair_expiry_frac(1.0);
                                    PAIR_COUNTDOWN.with(|cell| {
                                        *cell.borrow_mut() = Some((expires, expires, role));
                                    });
                                });
                            }
                            None => {
                                let message = tr(
                                    &lang,
                                    "Não consegui desenhar o QR; copie o endereço abaixo.",
                                    "Could not draw the QR; copy the address below.",
                                )
                                .to_string();
                                self.message(generation, move |app| {
                                    app.set_has_qr(false);
                                    PAIR_COUNTDOWN.with(|cell| *cell.borrow_mut() = None);
                                    app.set_pair_url(SharedString::from(browser_url));
                                    app.set_pair_msg(SharedString::from(message));
                                });
                            }
                        }
                    }
                    Err(message) => {
                        self.message(generation, move |app| {
                            app.set_pair_msg(SharedString::from(message))
                        });
                    }
                }
                self.set_action_busy("");
            }
            Action::Revoke { id } => {
                self.set_action_busy(&format!("revoke:{id}"));
                let path = format!("/api/pair/devices/{}", native_client::encode_segment(&id));
                let result = self
                    .guard_running(&lang)
                    .and_then(|()| self.api("DELETE", &path, None, quick, &lang));
                if let Err(message) = result {
                    self.message(generation, move |app| {
                        app.set_pair_msg(SharedString::from(message))
                    });
                }
                self.set_action_busy("");
                self.poll_devices(self.shared.generation.load(Ordering::SeqCst));
            }
            Action::CheckUpdate => {
                self.set_action_busy("update");
                let checking = tr(&lang, "Consultando o GitHub…", "Checking GitHub…").to_string();
                // Carregamento sem total conhecido: indeterminado.
                self.set_update_progress(generation, true, -1.0, checking.clone());
                self.message(generation, move |app| {
                    app.set_update_msg(SharedString::from(checking))
                });
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "GET",
                        "/api/update/check?force=1",
                        None,
                        Duration::from_secs(60),
                        &lang,
                    )
                });
                match result {
                    Ok(data) => {
                        let (text, available) = update_check_text(&data, &lang);
                        self.message(generation, move |app| {
                            app.set_update_msg(SharedString::from(text));
                            app.set_update_available(available);
                        });
                    }
                    Err(message) => {
                        self.message(generation, move |app| {
                            app.set_update_msg(SharedString::from(message));
                            app.set_update_available(false);
                        });
                    }
                }
                self.set_update_progress(generation, false, -1.0, String::new());
                self.set_action_busy("");
            }
            Action::SetChannel(channel) => {
                // Só os três canais do servidor; valor estranho da UI
                // não vira escrita silenciosa de "stable".
                if !["stable", "dev", "alpha"].contains(&channel.as_str()) {
                    return;
                }
                self.set_action_busy("update");
                self.set_update_progress(
                    generation,
                    true,
                    -1.0,
                    tr(&lang, "Consultando o GitHub…", "Checking GitHub…").into(),
                );
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "POST",
                        "/api/settings",
                        Some(&json!({"settings": {"updateChannel": channel}})),
                        quick,
                        &lang,
                    )
                });
                match result {
                    Ok(_) => {
                        // Igual ao painel: trocar de canal já verifica
                        // nele. Antes o app só dizia "toque em verificar"
                        // e um segundo toque/poll podia parecer "não achou"
                        // enquanto o painel (que salva+verifica) achava.
                        let saved = channel_saved_text(&lang, &channel);
                        let checking =
                            tr(&lang, "Consultando o GitHub…", "Checking GitHub…").to_string();
                        let channel_for_ui = channel.clone();
                        self.message(generation, move |app| {
                            app.set_update_channel(SharedString::from(channel_for_ui.as_str()));
                            app.set_update_msg(SharedString::from(format!("{saved} {checking}")));
                            app.set_update_available(false);
                        });
                        let result = self.guard_running(&lang).and_then(|()| {
                            self.api(
                                "GET",
                                "/api/update/check?force=1",
                                None,
                                Duration::from_secs(60),
                                &lang,
                            )
                        });
                        match result {
                            Ok(data) => {
                                let (text, available) = update_check_text(&data, &lang);
                                self.message(generation, move |app| {
                                    app.set_update_msg(SharedString::from(text));
                                    app.set_update_available(available);
                                });
                            }
                            Err(message) => {
                                self.message(generation, move |app| {
                                    app.set_update_msg(SharedString::from(message));
                                    app.set_update_available(false);
                                });
                            }
                        }
                    }
                    Err(message) => {
                        // Canal anterior continua valendo (selecionado
                        // não muda); erro fica no card, sem apagar o
                        // resultado anterior do canal que segue ativo.
                        let text = if lang == "en" {
                            format!("Could not save the chosen channel; the previous one still applies. {message}")
                        } else {
                            format!("Não consegui salvar o canal escolhido; o anterior continua valendo. {message}")
                        };
                        self.message(generation, move |app| {
                            app.set_update_msg(SharedString::from(text))
                        });
                    }
                }
                self.set_update_progress(generation, false, -1.0, String::new());
                self.set_action_busy("");
                self.poll_status(self.shared.generation.load(Ordering::SeqCst));
            }
            Action::ApplyUpdate => {
                self.set_action_busy("update");
                let applying = tr(
                    &lang,
                    "Baixando e instalando… o servidor reinicia sozinho.",
                    "Downloading and installing… the server restarts on its own.",
                )
                .to_string();
                self.message(generation, move |app| {
                    app.set_update_msg(SharedString::from(applying))
                });
                // Barra já visível (indeterminada) e poller de
                // progresso real enquanto o POST bloqueia o worker.
                self.set_update_progress(
                    generation,
                    true,
                    -1.0,
                    tr(&lang, "Preparando a atualização…", "Preparing the update…").into(),
                );
                // Poller SÓ depois do guard_running provar a
                // identidade: servidor alheio/fora do ar não recebe
                // nem leitura de /api/app/status.
                let result = self.guard_running(&lang).and_then(|()| {
                    let progress_stop = self.spawn_update_progress_poller(generation, &lang);
                    let result = self.api(
                        "POST",
                        "/api/update/apply",
                        None,
                        Duration::from_secs(600),
                        &lang,
                    );
                    progress_stop.store(true, Ordering::SeqCst);
                    result
                });
                match result {
                    Ok(data) => {
                        // Handoff automático: o supervisor relança o
                        // exe novo no modo nativo e esta janela encerra
                        // sozinha; geração nova descarta polls velhos.
                        let generation = self.shared.bump();
                        self.shared.clear_all_sticky();
                        let version = text_of(&data, "version");
                        let text = if lang == "en" {
                            format!("Updated to {version}. Meeting Panel restarts on its own in the new version…")
                        } else {
                            format!("Atualizado para {version}. O Meeting Panel reinicia sozinho na nova versão…")
                        };
                        self.message(generation, move |app| {
                            clear_qr(app);
                            app.set_update_msg(SharedString::from(text));
                            app.set_update_available(false);
                            // Download+instalação concluídos: barra
                            // cheia até a janela relançar na nova versão.
                            app.set_update_progress_visible(true);
                            app.set_update_progress_frac(1.0);
                            app.set_update_progress_text(SharedString::from(""));
                        });
                    }
                    Err(message) => {
                        self.set_update_progress(generation, false, -1.0, String::new());
                        self.message(generation, move |app| {
                            app.set_update_msg(SharedString::from(message))
                        });
                    }
                }
                self.set_action_busy("");
            }
            Action::Autostart(enabled) => {
                self.set_action_busy("autostart");
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "POST",
                        "/api/autostart",
                        Some(&json!({"enabled": enabled})),
                        quick,
                        &lang,
                    )
                });
                match result {
                    Ok(_) => self.shared.clear_sticky("autostart"),
                    Err(message) => {
                        self.shared.set_sticky("autostart", message.clone());
                        self.message(generation, move |app| {
                            app.set_autostart_msg(SharedString::from(message))
                        });
                    }
                }
                self.set_action_busy("");
                self.poll_status(self.shared.generation.load(Ordering::SeqCst));
            }
            Action::ObsSave {
                enabled,
                host,
                port,
                scene_cover,
                scene_part,
                scene_hidden,
                password,
            } => {
                self.set_action_busy("obs");
                // Duas chamadas: settings e senha. Parcial (settings
                // ok + senha falhou) é reportado como parcial, e o
                // campo da senha NÃO é limpo antes de confirmar —
                // senão o usuário perde a senha digitada no erro.
                let settings_result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "POST",
                        "/api/settings",
                        Some(&json!({"settings": {
                            "obsEnabled": enabled,
                            "obsHost": host,
                            "obsPort": port,
                            "obsSceneCover": scene_cover,
                            "obsScenePart": scene_part,
                            "obsSceneHidden": scene_hidden,
                        }})),
                        quick,
                        &lang,
                    )
                });
                match settings_result {
                    Err(message) => {
                        self.shared.set_sticky("obs", message.clone());
                        self.message(generation, move |app| {
                            app.set_obs_msg(SharedString::from(message))
                        });
                    }
                    Ok(_) if password.is_empty() => {
                        self.shared.clear_sticky("obs");
                        self.message(generation, |app| {
                            app.set_obs_dirty(false);
                        });
                    }
                    Ok(_) => {
                        // Senha só viaja neste POST, com identidade
                        // reconferida logo antes; nunca ecoa/loga.
                        let password_result = self.guard_running(&lang).and_then(|()| {
                            self.api(
                                "POST",
                                "/api/obs/password",
                                Some(&json!({"password": password})),
                                quick,
                                &lang,
                            )
                        });
                        match password_result {
                            Ok(_) => {
                                self.shared.clear_sticky("obs");
                                self.message(generation, |app| {
                                    app.set_obs_dirty(false);
                                    app.set_obs_password(SharedString::from(""));
                                });
                            }
                            Err(message) => {
                                let text = if lang == "en" {
                                    format!("OBS settings saved, but the password was not stored: {message} The password field was kept — save again to retry.")
                                } else {
                                    format!("Configurações do OBS salvas, mas a senha não foi guardada: {message} O campo da senha foi mantido — salve de novo para tentar outra vez.")
                                };
                                self.shared.set_sticky("obs", text.clone());
                                self.message(generation, move |app| {
                                    app.set_obs_msg(SharedString::from(text))
                                });
                            }
                        }
                    }
                }
                self.set_action_busy("");
                self.poll_status(self.shared.generation.load(Ordering::SeqCst));
                if enabled {
                    self.run_action(Action::ObsScenes, generation);
                }
            }
            Action::ObsClearPassword => {
                self.set_action_busy("obs");
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "POST",
                        "/api/obs/password",
                        Some(&json!({"password": ""})),
                        quick,
                        &lang,
                    )
                });
                match result {
                    Ok(_) => {
                        self.shared.clear_sticky("obs");
                        let text = tr(&lang, "Senha do OBS removida.", "OBS password removed.")
                            .to_string();
                        self.message(generation, move |app| {
                            app.set_obs_password(SharedString::from(""));
                            app.set_obs_msg(SharedString::from(text));
                        });
                    }
                    Err(message) => {
                        self.shared.set_sticky("obs", message.clone());
                        self.message(generation, move |app| {
                            app.set_obs_msg(SharedString::from(message))
                        });
                    }
                }
                self.set_action_busy("");
                self.poll_status(self.shared.generation.load(Ordering::SeqCst));
            }
            Action::BackupNow => {
                self.set_action_busy("storage");
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api("GET", "/api/backup", None, Duration::from_secs(30), &lang)
                });
                let text = match result {
                    Ok(data) => {
                        let dir = self.root.join("storage/runtime");
                        let stamp = std::time::SystemTime::now()
                            .duration_since(std::time::UNIX_EPOCH)
                            .map(|d| d.as_secs())
                            .unwrap_or(0);
                        let path = dir.join(format!("backup-{stamp}.json"));
                        let body =
                            serde_json::to_string_pretty(&data["backup"]).unwrap_or_default();
                        match std::fs::create_dir_all(&dir)
                            .and_then(|()| std::fs::write(&path, body))
                        {
                            Ok(()) => {
                                if lang == "en" {
                                    format!("Backup saved to {}", path.display())
                                } else {
                                    format!("Backup salvo em {}", path.display())
                                }
                            }
                            Err(_) => tr(
                                &lang,
                                "Não deu para salvar o backup.",
                                "Could not save the backup.",
                            )
                            .to_string(),
                        }
                    }
                    Err(message) => message,
                };
                self.message(generation, move |app| {
                    app.set_storage_msg(SharedString::from(text.clone()));
                    app.set_toast_text(SharedString::from(text));
                });
                self.set_action_busy("");
            }
            Action::PruneCache => {
                self.set_action_busy("storage");
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "POST",
                        "/api/cache/prune",
                        Some(&json!({})),
                        Duration::from_secs(120),
                        &lang,
                    )
                });
                let text = match result {
                    Ok(data) => {
                        let freed = fmt_bytes(data["freedBytes"].as_u64().unwrap_or(0));
                        if lang == "en" {
                            format!("Freed {freed}.")
                        } else {
                            format!("Liberado {freed}.")
                        }
                    }
                    Err(message) => message,
                };
                self.message(generation, move |app| {
                    app.set_storage_msg(SharedString::from(text.clone()));
                    app.set_toast_text(SharedString::from(text));
                });
                self.set_action_busy("");
                self.poll_status(self.shared.generation.load(Ordering::SeqCst));
            }
            Action::CopyDiagnostics => {
                self.set_action_busy("storage");
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "GET",
                        "/api/diagnostics",
                        None,
                        Duration::from_secs(30),
                        &lang,
                    )
                });
                let text = match result {
                    Ok(data) => {
                        let diag = text_of(&data, "diagnostics");
                        if copy_to_clipboard(&diag) {
                            tr(&lang, "Diagnósticos copiados.", "Diagnostics copied.").to_string()
                        } else {
                            diag
                        }
                    }
                    Err(message) => message,
                };
                self.message(generation, move |app| {
                    app.set_storage_msg(SharedString::from(text.clone()));
                    app.set_toast_text(SharedString::from(text));
                });
                self.set_action_busy("");
            }
            Action::ObsScenes => {
                let result = self.guard_running(&lang).and_then(|()| {
                    self.api(
                        "GET",
                        "/api/obs/scenes",
                        None,
                        Duration::from_secs(15),
                        &lang,
                    )
                });
                match result {
                    Ok(data) => {
                        let scenes: Vec<String> = data["scenes"]
                            .as_array()
                            .map(|list| {
                                list.iter()
                                    .filter_map(|name| name.as_str().map(str::to_string))
                                    .collect()
                            })
                            .unwrap_or_default();
                        let scenes_msg =
                            if scenes.is_empty() {
                                String::new()
                            } else {
                                tr(&lang,
                                "Cenas do OBS: toque em Capa/Parte/Ocultar para preencher o campo.",
                                "OBS scenes: tap Cover/Part/Hidden to fill the field.")
                                .to_string()
                            };
                        self.message(generation, move |app| {
                            app.set_scenes_msg(SharedString::from(scenes_msg));
                            let items: Vec<SceneItem> = scenes
                                .into_iter()
                                .map(|name| SceneItem {
                                    name: SharedString::from(name),
                                })
                                .collect();
                            app.set_scenes(ModelRc::new(VecModel::from(items)));
                        });
                    }
                    Err(_) => {
                        // Igual ao web: autocomplete é ajuda, não erro —
                        // campo livre continua valendo.
                        self.message(generation, |app| {
                            app.set_scenes(ModelRc::new(VecModel::from(Vec::<SceneItem>::new())));
                            app.set_scenes_msg(SharedString::from(""));
                        });
                    }
                }
            }
        }
    }

    fn run_supervisor_op(&self, op: &str) {
        // Geração nova antes: resultado de poll/ação anterior não
        // pode pousar sobre o servidor reiniciado/encerrado.
        let generation = self.shared.bump();
        self.shared.clear_all_sticky();
        self.set_busy(true);
        let lang = self.shared.lang();
        let (status, failure) = {
            let mut guard = match self.supervisor.lock() {
                Ok(guard) => guard,
                Err(poisoned) => poisoned.into_inner(),
            };
            let result = match op {
                "restart" => {
                    self.shared.state.store(STATE_RESTARTING, Ordering::SeqCst);
                    self.apply_supervisor_status(&Status::Restarting, generation);
                    guard.restart()
                }
                "shutdown" => {
                    // Coordenado com o supervisor: ele manda o
                    // /api/shutdown (flush) só no filho nosso e marca
                    // Stopped — nada ressuscita o servidor depois.
                    guard.stop();
                    Ok(())
                }
                _ => guard.start(),
            };
            (guard.status(), result.err())
        };
        self.apply_supervisor_status(&status, generation);
        self.set_busy(false);
        if let Some(message) = failure {
            let _ = message;
        }
        if matches!(status, Status::Running { .. }) {
            self.poll_status(self.shared.generation.load(Ordering::SeqCst));
            self.poll_devices(self.shared.generation.load(Ordering::SeqCst));
        }
        if op == "shutdown" && matches!(status, Status::Stopped) {
            let text = tr(&lang,
                "Servidor encerrado. Use Iniciar servidor (aba Servidor) ou abra o programa de novo.",
                "Server shut down. Use Start server (Server tab) or open the program again.")
                .to_string();
            self.message(generation, move |app| {
                app.set_status_text(SharedString::from(text));
                app.set_week_title(SharedString::from(""));
                app.set_week_detail(SharedString::from(""));
                app.set_week_loaded(false);
                clear_qr(app);
            });
        }
    }

    fn run(mut self, receiver: std::sync::mpsc::Receiver<Command>) {
        let mut queue: std::collections::VecDeque<Command> = std::collections::VecDeque::new();
        loop {
            let command = match queue.pop_front() {
                Some(command) => command,
                None => match receiver.recv() {
                    Ok(command) => command,
                    Err(_) => return,
                },
            };
            // Coalesce polls acumulados atrás de uma ação longa
            // (update): só o mais novo de cada tipo interessa.
            while let Ok(pending) = receiver.try_recv() {
                if pending.is_poll() {
                    queue.retain(|queued| {
                        std::mem::discriminant(queued) != std::mem::discriminant(&pending)
                    });
                }
                queue.push_back(pending);
            }
            // Panic num comando não mata o worker (janela ficaria
            // sem restart/shutdown): captura, libera o single-flight
            // e o busy, e segue para o próximo comando.
            let release_bit = match &command {
                Command::Start | Command::Restart | Command::Shutdown => INFLIGHT_SUPERVISOR,
                Command::Action { action, .. } => action.inflight_bit(),
                _ => 0,
            };
            let worker = &self;
            let outcome = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
                match command {
                    Command::Start => worker.run_supervisor_op("start"),
                    Command::Restart => worker.run_supervisor_op("restart"),
                    Command::Shutdown => worker.run_supervisor_op("shutdown"),
                    Command::PollStatus { generation } => worker.poll_status(generation),
                    Command::PollDevices { generation } => worker.poll_devices(generation),
                    Command::PollMeeting { generation } => worker.poll_meeting(generation),
                    Command::Action { generation, action } => {
                        if generation == worker.shared.generation.load(Ordering::SeqCst) {
                            worker.run_action(action, generation);
                        }
                        // Geração velha: ação de antes do restart/
                        // handoff não executa sobre o servidor novo.
                    }
                }
            }));
            self.shared.release(release_bit);
            if outcome.is_err() {
                eprintln!("meetingpanel: comando da janela nativa falhou; worker segue vivo.");
                self.set_busy(false);
                self.set_action_busy("");
            }
            let _ = &mut self;
        }
    }
}

thread_local! {
    /// Contagem do QR na thread da UI: (restante, total, papel).
    static PAIR_COUNTDOWN: std::cell::RefCell<Option<(u64, u64, String)>> =
        const { std::cell::RefCell::new(None) };
}

/// O que "fechar a janela" significa: com bandeja, esconde e o
/// servidor segue no ar; sem bandeja, encerra o programa. Vale igual
/// para o botão da barra própria e para o fechamento pelo SO.
#[derive(Debug, PartialEq, Eq)]
enum CloseAction {
    HideToTray,
    Quit,
}

fn close_action(has_tray: bool) -> CloseAction {
    if has_tray {
        CloseAction::HideToTray
    } else {
        CloseAction::Quit
    }
}

/// Ícone da bandeja gerado em código: logo B (brand/app-icon.svg) sobre
/// o fundo escuro do manifest, sem asset novo no repo.
fn tray_icon(error: bool) -> slint::Image {
    // Fundo wine em erro (não é só cor: o status textual na janela diz o
    // mesmo para leitor de tela).
    let ground: [u8; 4] = if error {
        [0x94, 0x29, 0x24, 0xff]
    } else {
        [0x17, 0x15, 0x12, 0xff]
    };
    const PAPER: [u8; 4] = [0xf6, 0xf5, 0xf2, 0xff];
    const BARS: [[u8; 4]; 3] = [
        [0x2a, 0x6b, 0x77, 0xff],
        [0xab, 0x78, 0x00, 0xff],
        [0x94, 0x29, 0x24, 0xff],
    ];
    let size = 64u32;
    let mut buffer = slint::SharedPixelBuffer::<slint::Rgba8Pixel>::new(size, size);
    let pixels = buffer.make_mut_slice();
    for y in 0..size {
        for x in 0..size {
            // 2x2 supersample, grade 64 com inset .08 (como src/icons.rs).
            let mut acc = [0u32; 4];
            for dy in 0..2 {
                for dx in 0..2 {
                    let u = (2 * x + dx) as f32 / (2 * size) as f32;
                    let v = (2 * y + dy) as f32 / (2 * size) as f32;
                    let cx = u.clamp(0.20, 0.80);
                    let cy = v.clamp(0.20, 0.80);
                    let mut px = if (u - cx).hypot(v - cy) <= 0.20 {
                        ground
                    } else {
                        [0, 0, 0, 0]
                    };
                    let (gx, gy) = ((u - 0.08) / (0.84 / 64.0), (v - 0.08) / (0.84 / 64.0));
                    let rr = |rx: f32, ry: f32, w: f32, h: f32, rad: f32| {
                        let cx = gx.clamp(rx + rad, rx + w - rad);
                        let cy = gy.clamp(ry + rad, ry + h - rad);
                        (gx - cx).hypot(gy - cy) <= rad
                    };
                    if rr(7.0, 10.0, 50.0, 36.0, 7.0) || rr(25.0, 50.0, 14.0, 4.0, 2.0) {
                        px = PAPER;
                    }
                    for (i, (sy, w)) in [(17.0, 34.0), (27.0, 24.0), (37.0, 29.0)]
                        .iter()
                        .enumerate()
                    {
                        if rr(15.0, *sy, *w, 6.0, 3.0) {
                            px = BARS[i];
                        }
                    }
                    for (a, c) in acc.iter_mut().zip(px) {
                        *a += c as u32;
                    }
                }
            }
            let [r, g, b, a] = acc.map(|c| (c / 4) as u8);
            pixels[(y * size + x) as usize] = slint::Rgba8Pixel { r, g, b, a };
        }
    }
    slint::Image::from_rgba8(buffer)
}

/// Reduzir movimento: env explícita ou, no Linux/GNOME, o
/// `enable-animations=false` do sistema (lido uma vez na abertura).
/// Windows não tem leitura segura sem FFI/dependência nova: só env.
/// Versões por cfg separadas: com o bloco Linux removido pelo cfg,
/// a forma única virava `if .. { return true; } false` no Windows
/// e o clippy do CI reprovava (needless_bool, run 213).
fn reduce_motion_env() -> bool {
    matches!(
        std::env::var("MEETINGPANEL_REDUCE_MOTION").as_deref(),
        Ok("1" | "true" | "yes")
    )
}

#[cfg(target_os = "linux")]
fn reduce_motion() -> bool {
    reduce_motion_env()
        || std::process::Command::new("gsettings")
            .args(["get", "org.gnome.desktop.interface", "enable-animations"])
            .output()
            .map(|output| String::from_utf8_lossy(&output.stdout).trim() == "false")
            .unwrap_or(false)
}

#[cfg(not(target_os = "linux"))]
fn reduce_motion() -> bool {
    reduce_motion_env()
}

pub fn run(config: Config) -> i32 {
    let port = config.port;
    let autostart = config.autostart;
    let root = config.root.clone();
    let supervisor = match Supervisor::new(config) {
        Ok(supervisor) => Arc::new(Mutex::new(supervisor)),
        Err(StartError::AlreadyRunning) => {
            eprintln!("meetingpanel: já está rodando em http://127.0.0.1:{port}/panel");
            if !autostart {
                crate::open_browser(port);
            }
            return 0;
        }
        Err(StartError::Failed(message)) => {
            eprintln!("meetingpanel: {message}");
            return 1;
        }
    };

    let app = match AppWindow::new() {
        Ok(app) => app,
        Err(error) => {
            eprintln!("meetingpanel: não consegui abrir a janela nativa: {error}");
            return 1;
        }
    };

    let prefs = Arc::new(Mutex::new(load_prefs(&root)));
    let initial_lang = prefs
        .lock()
        .ok()
        .and_then(|prefs| prefs.lang_choice.clone())
        .unwrap_or_else(|| "pt".to_string());
    let shared = Arc::new(Shared {
        generation: AtomicU64::new(0),
        state: AtomicU8::new(STATE_STARTING),
        lang: Mutex::new(initial_lang.clone()),
        lang_choice: Mutex::new(
            prefs
                .lock()
                .ok()
                .and_then(|prefs| prefs.lang_choice.clone()),
        ),
        autostart_active: Mutex::new(false),
        inflight: AtomicU32::new(0),
        sticky: Mutex::new(StickyMsgs::default()),
    });
    {
        let prefs = prefs.lock().unwrap();
        app.set_theme_choice(SharedString::from(prefs.theme.as_str()));
        app.set_font_choice(SharedString::from(prefs.font.as_str()));
    }
    app.set_lang(SharedString::from(initial_lang.as_str()));
    app.set_reduce_motion(reduce_motion());
    if let Ok(tab) = std::env::var("MEETINGPANEL_NATIVE_TAB") {
        app.set_tab(match tab.trim() {
            "meeting" => 1,
            "pair" => 2,
            "server" => 3,
            "more" => 4,
            _ => 0,
        });
    }
    // Env força tamanho p/ teste/print responsivo (não persiste).
    if let Ok(value) = std::env::var("MEETINGPANEL_NATIVE_SIZE") {
        if let Some((w, h)) = value.trim().split_once('x') {
            if let (Ok(w), Ok(h)) = (w.parse::<f32>(), h.parse::<f32>()) {
                app.window().set_size(slint::LogicalSize::new(w, h));
                app.set_wide(w >= 920.0);
                app.set_medium(w >= 680.0);
                app.set_compact(w < 560.0);
            }
        }
    }
    apply_texts(&app, &initial_lang);
    app.set_address(SharedString::from(format!("127.0.0.1:{port}")));
    app.set_seal_text(SharedString::from(seal_label(
        &initial_lang,
        STATE_STARTING,
        port,
    )));
    app.set_status_text(SharedString::from(status_label(
        &initial_lang,
        &Status::Starting,
    )));
    app.set_week_title(SharedString::from(tr(
        &initial_lang,
        "Carregando…",
        "Loading…",
    )));

    app.set_win_icon(tray_icon(false));

    // Bandeja no mesmo event loop; se a plataforma não tiver, segue sem.
    let tray = Tray::new().ok();
    if let Some(tray) = &tray {
        tray.set_icon_image(tray_icon(false));
    }
    let tray_weak = tray.as_ref().map(|t| t.as_weak());
    // Rótulo/tooltip do fechar dizem a verdade: com bandeja, fechar
    // só esconde; sem, encerra.
    app.set_win_has_tray(tray.is_some());

    // Thread de comandos serializada: supervisor + API fora da UI.
    let (sender, receiver) = std::sync::mpsc::channel::<Command>();
    {
        let worker = Worker {
            port,
            root: root.clone(),
            supervisor: supervisor.clone(),
            shared: shared.clone(),
            weak: app.as_weak(),
            tray: tray_weak.clone(),
        };
        std::thread::spawn(move || worker.run(receiver));
    }
    let send_action = {
        let sender = sender.clone();
        let shared = shared.clone();
        move |action: Action| {
            // Single-flight na entrada: duplicado nem entra na fila.
            let bit = action.inflight_bit();
            if !shared.claim(bit) {
                return;
            }
            if sender
                .send(Command::Action {
                    generation: shared.generation.load(Ordering::SeqCst),
                    action,
                })
                .is_err()
            {
                shared.release(bit);
            }
        }
    };
    shared.claim(INFLIGHT_SUPERVISOR);
    let _ = sender.send(Command::Start);

    // Vigia crash/handoff do filho e reflete na janela (sem relançar
    // sozinho: quem relança é o botão, para não reiniciar no meio da
    // reunião). Transição p/ erro/handoff invalida eventos velhos.
    let watch_timer = slint::Timer::default();
    {
        let supervisor = supervisor.clone();
        let shared = shared.clone();
        let weak = app.as_weak();
        let tray_weak = tray_weak.clone();
        // Segunda abertura pede foco via POST /api/app/focus (arquivo
        // stamp): mostrar a janela mesmo escondida na bandeja. O
        // stamp inicial é o atual p/ não focar sozinho ao abrir.
        let focus_root = root.clone();
        let mut last_focus_stamp = crate::instance::focus_stamp(&root);
        watch_timer.start(
            slint::TimerMode::Repeated,
            Duration::from_secs(2),
            move || {
                let stamp = crate::instance::focus_stamp(&focus_root);
                if stamp != last_focus_stamp {
                    last_focus_stamp = stamp;
                    if let Some(app) = weak.upgrade() {
                        let _ = app.show();
                    }
                }
                let Ok(mut guard) = supervisor.try_lock() else {
                    return;
                };
                let status = guard.poll();
                let exit_for_update = guard.should_exit_for_update();
                drop(guard);
                if exit_for_update {
                    // Exe novo já relançado no modo nativo: esta
                    // janela (build antiga, segurando o `.old.exe`)
                    // encerra sozinha; o stop final é no-op no
                    // handoff p/ não matar a adoção.
                    let _ = slint::quit_event_loop();
                    return;
                }
                let state = state_of(&status);
                let previous = shared.state.swap(state, Ordering::SeqCst);
                if previous == state {
                    return;
                }
                if state != STATE_RUNNING {
                    // Toda transição para fora de Running invalida
                    // eventos velhos e limpa QR/erro grudado.
                    shared.bump();
                    shared.clear_all_sticky();
                }
                let lang = shared.lang();
                let kind = status_kind(state).to_string();
                let label = if state == STATE_RUNNING {
                    String::new()
                } else {
                    status_label(&lang, &status)
                };
                let seal = seal_label(&lang, state, port);
                let error = matches!(status, Status::Error(_) | Status::HandedOff { .. });
                let tray_weak = tray_weak.clone();
                if let Some(app) = weak.upgrade() {
                    if !app.get_busy() {
                        app.set_status_kind(SharedString::from(kind));
                        app.set_status_text(SharedString::from(label));
                        app.set_seal_text(SharedString::from(seal));
                        if state != STATE_RUNNING {
                            app.set_air_kind(SharedString::from(""));
                            app.set_air_text(SharedString::from(""));
                            app.set_meet_loaded(false);
                            app.set_meet_on_air(false);
                            clear_qr(&app);
                        }
                    }
                    if let Some(tray) = tray_weak.as_ref().and_then(|t| t.upgrade()) {
                        tray.set_icon_image(tray_icon(error));
                    }
                }
            },
        );
    }

    // Polls do /app: status a cada 5 s, aparelhos a cada 15 s na aba
    // Parear; pausados com a janela escondida (bandeja).
    let poll_timer = slint::Timer::default();
    {
        let sender = sender.clone();
        let shared = shared.clone();
        let weak = app.as_weak();
        let mut tick: u64 = 0;
        poll_timer.start(
            slint::TimerMode::Repeated,
            Duration::from_secs(5),
            move || {
                tick += 1;
                let Some(app) = weak.upgrade() else { return };
                if !app.window().is_visible() {
                    return;
                }
                let generation = shared.generation.load(Ordering::SeqCst);
                let _ = sender.send(Command::PollStatus { generation });
                if app.get_tab() == 2 && tick.is_multiple_of(3) {
                    let _ = sender.send(Command::PollDevices { generation });
                }
            },
        );
    }

    // Contagem regressiva do QR (1 s), com barra e expiração.
    let qr_timer = slint::Timer::default();
    {
        let weak = app.as_weak();
        let shared = shared.clone();
        qr_timer.start(
            slint::TimerMode::Repeated,
            Duration::from_secs(1),
            move || {
                let Some(app) = weak.upgrade() else { return };
                if !app.get_has_qr() {
                    return;
                }
                let lang = shared.lang();
                PAIR_COUNTDOWN.with(|cell| {
                    let mut slot = cell.borrow_mut();
                    let Some((remaining, total, role)) = slot.as_mut() else {
                        return;
                    };
                    if *remaining == 0 {
                        *slot = None;
                        app.set_has_qr(false);
                        app.set_qr_expired(true);
                        app.set_pair_url(SharedString::from(""));
                        app.set_pair_msg(SharedString::from(""));
                        return;
                    }
                    let role_label = if role == "operate" {
                        tr(&lang, "operar", "operate")
                    } else {
                        tr(&lang, "só ver", "view only")
                    };
                    app.set_pair_msg(SharedString::from(format!(
                        "{} {}:{:02} · {}",
                        tr(&lang, "Válido por", "Valid for"),
                        *remaining / 60,
                        *remaining % 60,
                        role_label
                    )));
                    app.set_pair_expiry_frac(*remaining as f32 / (*total).max(1) as f32);
                    *remaining -= 1;
                });
            },
        );
    }

    // Reunião ao vivo: 1 s só com a aba Reunião visível (timer e
    // parte atual andam; nas outras abas, zero custo).
    let meeting_timer = slint::Timer::default();
    {
        let sender = sender.clone();
        let shared = shared.clone();
        let weak = app.as_weak();
        meeting_timer.start(
            slint::TimerMode::Repeated,
            Duration::from_secs(1),
            move || {
                let Some(app) = weak.upgrade() else { return };
                if !app.window().is_visible() || app.get_tab() != 1 {
                    return;
                }
                let generation = shared.generation.load(Ordering::SeqCst);
                let _ = sender.send(Command::PollMeeting { generation });
            },
        );
    }

    // Abertura no navegador só com o servidor nosso no ar; fora do ar
    // (clique na bandeja, handoff) mostra a janela com o estado.
    let open = {
        let weak = app.as_weak();
        let shared = shared.clone();
        move |path: &'static str| {
            let weak = weak.clone();
            let shared = shared.clone();
            move || {
                if shared.state.load(Ordering::SeqCst) == STATE_RUNNING {
                    crate::open_url(&format!("http://127.0.0.1:{port}{path}"));
                } else if let Some(app) = weak.upgrade() {
                    let _ = app.show();
                }
            }
        }
    };
    app.on_open_panel(open("/panel"));
    app.on_open_remote(open("/remote"));
    app.on_open_overlay(open("/overlay"));

    // Retry: filho caído sobe de novo; erro de API só repolla.
    // nesses estados e o PollStatus sozinho não sobe o servidor.
    {
        let sender = sender.clone();
        let shared = shared.clone();
        app.on_retry(move || {
            let generation = shared.generation.load(Ordering::SeqCst);
            match shared.state.load(Ordering::SeqCst) {
                STATE_ERROR | STATE_STOPPED => {
                    if shared.claim(INFLIGHT_SUPERVISOR) && sender.send(Command::Restart).is_err() {
                        shared.release(INFLIGHT_SUPERVISOR);
                    }
                }
                STATE_HANDOFF => {
                    if shared.claim(INFLIGHT_SUPERVISOR) && sender.send(Command::Restart).is_err() {
                        shared.release(INFLIGHT_SUPERVISOR);
                    }
                }
                _ => {
                    let _ = sender.send(Command::PollStatus { generation });
                }
            }
        });
    }

    {
        let sender = sender.clone();
        let shared = shared.clone();
        app.on_tab_changed(move |tab| {
            let generation = shared.generation.load(Ordering::SeqCst);
            let _ = sender.send(Command::PollStatus { generation });
            if tab == 1 {
                let _ = sender.send(Command::PollMeeting { generation });
            }
            if tab == 2 {
                let _ = sender.send(Command::PollDevices { generation });
            }
            if tab == 3 {
                let _ = sender.send(Command::Action {
                    generation,
                    action: Action::ObsScenes,
                });
            }
        });
    }

    {
        let send_action = send_action.clone();
        app.on_meet_cover(move || send_action(Action::Meeting("cover".into())));
    }
    {
        let send_action = send_action.clone();
        app.on_meet_hide(move || send_action(Action::Meeting("hide".into())));
    }
    {
        let send_action = send_action.clone();
        app.on_meet_show_part(move || send_action(Action::Meeting("part".into())));
    }
    {
        let send_action = send_action.clone();
        app.on_meet_next_cue(move || send_action(Action::Meeting("nextCue".into())));
    }
    {
        let send_action = send_action.clone();
        app.on_meet_timer_cmd(move |command| {
            send_action(Action::Meeting(format!("timer-{command}")));
        });
    }
    {
        let send_action = send_action.clone();
        let weak = app.as_weak();
        app.on_lan_toggle(move || {
            if let Some(app) = weak.upgrade() {
                send_action(Action::Lan(!app.get_lan_desired()));
            }
        });
    }
    {
        let send_action = send_action.clone();
        let weak = app.as_weak();
        app.on_mdns_toggle(move || {
            if let Some(app) = weak.upgrade() {
                send_action(Action::Mdns(!app.get_mdns_desired()));
            }
        });
    }
    {
        let send_action = send_action.clone();
        let weak = app.as_weak();
        app.on_pair_new(move || {
            if let Some(app) = weak.upgrade() {
                send_action(Action::PairToken {
                    role: app.get_pair_role().to_string(),
                });
            }
        });
    }
    {
        let weak = app.as_weak();
        let shared = shared.clone();
        app.on_copy_url(move || {
            let Some(app) = weak.upgrade() else { return };
            // Gate de estado: só copia QR válido de servidor nosso
            // no ar (nunca URL velha após parar/expirar/handoff).
            if shared.state.load(Ordering::SeqCst) != STATE_RUNNING || !app.get_has_qr() {
                return;
            }
            let url = app.get_pair_url().to_string();
            if url.is_empty() {
                return;
            }
            let generation = shared.generation.load(Ordering::SeqCst);
            let lang = shared.lang();
            let weak = weak.clone();
            let shared = shared.clone();
            std::thread::spawn(move || {
                let copied = copy_to_clipboard(&url);
                let text = if copied {
                    tr(&lang, "Endereço copiado.", "Address copied.")
                } else {
                    tr(
                        &lang,
                        "Não deu para copiar — copie o endereço acima.",
                        "Could not copy — copy the address above.",
                    )
                }
                .to_string();
                let shared = shared.clone();
                let _ = weak.upgrade_in_event_loop(move |app| {
                    if shared.generation.load(Ordering::SeqCst) != generation
                        || app.get_pair_url().as_str() != url.as_str()
                    {
                        return;
                    }
                    // Não sobrescreve a contagem se o QR segue válido:
                    // a mensagem volta no próximo tick de 1 s.
                    app.set_pair_msg(SharedString::from(text));
                });
            });
        });
    }
    {
        let send_action = send_action.clone();
        app.on_revoke(move |id| send_action(Action::Revoke { id: id.to_string() }));
    }
    {
        let send_action = send_action.clone();
        app.on_backup_now(move || send_action(Action::BackupNow));
    }
    {
        let send_action = send_action.clone();
        app.on_prune_cache(move || send_action(Action::PruneCache));
    }
    {
        let send_action = send_action.clone();
        app.on_copy_diagnostics(move || send_action(Action::CopyDiagnostics));
    }
    {
        let send_action = send_action.clone();
        app.on_test_obs(move || send_action(Action::ObsScenes));
    }
    {
        let weak = app.as_weak();
        let shared = shared.clone();
        app.on_copy_address(move || {
            if weak.upgrade().is_none() {
                return;
            }
            if shared.state.load(Ordering::SeqCst) != STATE_RUNNING {
                return;
            }
            let url = format!("http://127.0.0.1:{port}/panel");
            let lang = shared.lang();
            let weak = weak.clone();
            std::thread::spawn(move || {
                let ok = copy_to_clipboard(&url);
                let text = if ok {
                    tr(&lang, "Endereço copiado.", "Address copied.")
                } else {
                    tr(&lang, "Não deu para copiar.", "Could not copy.")
                }
                .to_string();
                let _ = weak
                    .upgrade_in_event_loop(move |app| app.set_toast_text(SharedString::from(text)));
            });
        });
    }
    {
        let root = root.clone();
        app.on_open_data_folder(move || {
            crate::open_url(&root.to_string_lossy());
        });
    }
    {
        let root = root.clone();
        app.on_open_logs(move || {
            crate::open_url(&root.join("storage").to_string_lossy());
        });
    }
    {
        let sender = sender.clone();
        let shared = shared.clone();
        app.on_refresh_now(move || {
            let generation = shared.generation.load(Ordering::SeqCst);
            let _ = sender.send(Command::PollStatus { generation });
            let _ = sender.send(Command::PollDevices { generation });
        });
    }
    {
        let send_action = send_action.clone();
        app.on_check_update(move || send_action(Action::CheckUpdate));
    }
    {
        let send_action = send_action.clone();
        app.on_apply_update(move || send_action(Action::ApplyUpdate));
    }
    {
        let send_action = send_action.clone();
        app.on_channel_changed(move |channel| send_action(Action::SetChannel(channel.to_string())));
    }
    {
        let send_action = send_action.clone();
        let shared = shared.clone();
        app.on_autostart_toggle(move || {
            let active = shared
                .autostart_active
                .lock()
                .map(|active| *active)
                .unwrap_or(false);
            send_action(Action::Autostart(!active));
        });
    }
    {
        let send_action = send_action.clone();
        let weak = app.as_weak();
        app.on_obs_save(move || {
            let Some(app) = weak.upgrade() else { return };
            let host = {
                let host = app.get_obs_host().trim().to_string();
                if host.is_empty() {
                    "127.0.0.1".into()
                } else {
                    host
                }
            };
            let port = app.get_obs_port().trim().parse::<u16>().unwrap_or(4455);
            let password = app.get_obs_password().to_string();
            // Campo só limpa depois que o servidor confirma (worker):
            // limpar antes perdia a senha digitada se o save falhasse.
            send_action(Action::ObsSave {
                enabled: app.get_obs_enabled(),
                host,
                port,
                scene_cover: app.get_obs_scene_cover().trim().to_string(),
                scene_part: app.get_obs_scene_part().trim().to_string(),
                scene_hidden: app.get_obs_scene_hidden().trim().to_string(),
                password,
            });
        });
    }
    {
        let send_action = send_action.clone();
        app.on_obs_clear_password(move || send_action(Action::ObsClearPassword));
    }
    {
        let weak = app.as_weak();
        app.on_scene_assign(move |scene, target| {
            let Some(app) = weak.upgrade() else { return };
            match target.as_str() {
                "cover" => app.set_obs_scene_cover(scene),
                "part" => app.set_obs_scene_part(scene),
                _ => app.set_obs_scene_hidden(scene),
            }
            app.set_obs_dirty(true);
        });
    }

    let restart = {
        let sender = sender.clone();
        let shared = shared.clone();
        let weak = app.as_weak();
        move || {
            // Guarda anti-duplo: janela e bandeja chamam o mesmo
            // caminho; sem isto, 2 cliques enfileiravam 2 reinícios.
            if let Some(app) = weak.upgrade() {
                if app.get_busy() {
                    return;
                }
            }
            // Em handoff, Reiniciar tenta o relançamento do exe
            // novo já (supervisor::restart), sem fechar na mão.
            if shared.claim(INFLIGHT_SUPERVISOR) && sender.send(Command::Restart).is_err() {
                shared.release(INFLIGHT_SUPERVISOR);
            }
        }
    };
    app.on_restart_server(restart.clone());
    {
        let sender = sender.clone();
        let shared = shared.clone();
        app.on_shutdown_server(move || {
            if shared.claim(INFLIGHT_SUPERVISOR) && sender.send(Command::Shutdown).is_err() {
                shared.release(INFLIGHT_SUPERVISOR);
            }
        });
    }

    let quit = {
        let supervisor = supervisor.clone();
        move || {
            // try_lock: sair durante um reinício não congela a UI
            // esperando o mutex; o stop final após o event loop espera.
            if let Ok(mut guard) = supervisor.try_lock() {
                guard.stop();
            }
            let _ = slint::quit_event_loop();
        }
    };
    app.on_quit(quit.clone());

    // Preferências por aparelho: persistem em storage/runtime.
    {
        let prefs = prefs.clone();
        let root = root.clone();
        app.on_theme_changed(move |choice| {
            if let Ok(mut prefs) = prefs.lock() {
                prefs.theme = choice.to_string();
                save_prefs(&root, &prefs);
            }
        });
    }
    {
        let prefs = prefs.clone();
        let root = root.clone();
        app.on_font_changed(move |choice| {
            if let Ok(mut prefs) = prefs.lock() {
                prefs.font = choice.to_string();
                save_prefs(&root, &prefs);
            }
        });
    }
    {
        let prefs = prefs.clone();
        let root = root.clone();
        let shared = shared.clone();
        let weak = app.as_weak();
        let sender = sender.clone();
        app.on_lang_changed(move |choice| {
            let lang = choice.to_string();
            if let Ok(mut prefs) = prefs.lock() {
                prefs.lang_choice = Some(lang.clone());
                save_prefs(&root, &prefs);
            }
            if let Ok(mut current) = shared.lang.lock() {
                *current = lang.clone();
            }
            if let Ok(mut choice_slot) = shared.lang_choice.lock() {
                *choice_slot = Some(lang.clone());
            }
            if let Some(app) = weak.upgrade() {
                app.set_lang(SharedString::from(lang.as_str()));
                apply_texts(&app, &lang);
                // Status dinâmico (selos/mensagens) re-renderiza já.
                let generation = shared.generation.load(Ordering::SeqCst);
                let _ = sender.send(Command::PollStatus { generation });
                let _ = sender.send(Command::PollDevices { generation });
            }
        });
    }

    if let Some(tray) = &tray {
        let weak = app.as_weak();
        tray.on_show_window(move || {
            if let Some(app) = weak.upgrade() {
                let _ = app.show();
            }
        });
        tray.on_open_panel(open("/panel"));
        tray.on_restart_server(restart);
        tray.on_quit(quit);
    }

    // Com bandeja, fechar a janela esconde (servidor segue no ar na
    // reunião; sair é pelo menu/botão Sair). Sem bandeja, fechar
    // encerra, como documentado. No --autostart a janela nasce
    // escondida e "Mostrar janela" da bandeja é o caminho de volta.
    // O botão Fechar da barra própria e o fechamento pelo SO
    // (Alt+F4/botão do WM) passam pela mesma regra: `close_action`.
    // Primeira vez com bandeja: aviso único antes de esconder (quem
    // cancela não marca como visto; o aviso volta no próximo fechar).
    let tray_notice_pending =
        |prefs: &Arc<Mutex<Prefs>>| prefs.lock().map(|p| !p.tray_notice_seen).unwrap_or(false);
    {
        let has_tray = tray.is_some();
        let prefs = prefs.clone();
        let weak = app.as_weak();
        app.window().on_close_requested(move || {
            if close_action(has_tray) == CloseAction::HideToTray {
                if let Some(app) = weak.upgrade() {
                    if tray_notice_pending(&prefs) {
                        if app.get_confirm_kind().is_empty() {
                            app.set_confirm_kind(SharedString::from("tray-close"));
                        }
                    } else {
                        let _ = app.hide();
                    }
                }
                slint::CloseRequestResponse::KeepWindowShown
            } else {
                // Sem bandeja, fechar encerra de verdade: o loop é
                // until-quit (abaixo), então esconder não basta.
                let _ = slint::quit_event_loop();
                slint::CloseRequestResponse::HideWindow
            }
        });
    }

    // Captions da barra de título própria.
    {
        let weak = app.as_weak();
        app.on_win_minimize(move || {
            if let Some(app) = weak.upgrade() {
                app.window().set_minimized(true);
            }
        });
    }
    {
        let weak = app.as_weak();
        app.on_win_toggle_maximize(move || {
            if let Some(app) = weak.upgrade() {
                let window = app.window();
                window.set_maximized(!window.is_maximized());
            }
        });
    }
    {
        let has_tray = tray.is_some();
        let prefs = prefs.clone();
        let weak = app.as_weak();
        app.on_win_close(move || {
            let Some(app) = weak.upgrade() else { return };
            match close_action(has_tray) {
                CloseAction::HideToTray if tray_notice_pending(&prefs) => {
                    app.set_confirm_kind(SharedString::from("tray-close"));
                }
                CloseAction::HideToTray => {
                    let _ = app.hide();
                }
                CloseAction::Quit => {
                    let _ = app.hide();
                    let _ = slint::quit_event_loop();
                }
            }
        });
    }
    {
        // Aviso único aceito: persiste e esconde (só chega aqui com
        // bandeja; sem bandeja o modal nunca abre).
        let prefs = prefs.clone();
        let root = root.clone();
        let weak = app.as_weak();
        app.on_win_close_confirmed(move || {
            if let Ok(mut prefs) = prefs.lock() {
                prefs.tray_notice_seen = true;
                save_prefs(&root, &prefs);
            }
            if let Some(app) = weak.upgrade() {
                let _ = app.hide();
            }
        });
    }

    // Env força maximizado p/ teste/print (não persiste).
    if std::env::var_os("MEETINGPANEL_NATIVE_MAXIMIZED").is_some() {
        app.window().set_maximized(true);
    }
    // Env grava um print PPM da janela e encerra (teste/print
    // responsivo, como THEME/TAB/SIZE; não persiste nada). Só em
    // build debug: em release o hook não existe — nada de env
    // escrevendo arquivo e encerrando a janela do operador.
    let snapshot_timer = slint::Timer::default();
    #[cfg(debug_assertions)]
    if let Ok(path) = std::env::var("MEETINGPANEL_NATIVE_SNAPSHOT") {
        let weak = app.as_weak();
        snapshot_timer.start(
            slint::TimerMode::SingleShot,
            Duration::from_secs(2),
            move || {
                if let Some(app) = weak.upgrade() {
                    if let Ok(buffer) = app.window().take_snapshot() {
                        let (w, h) = (buffer.width(), buffer.height());
                        let mut ppm = format!("P6\n{w} {h}\n255\n").into_bytes();
                        for px in buffer.as_slice() {
                            ppm.extend_from_slice(&[px.r, px.g, px.b]);
                        }
                        let _ = std::fs::write(&path, ppm);
                    }
                }
                let _ = slint::quit_event_loop();
            },
        );
    }

    // Loop until-quit nos dois modos: esconder na bandeja não pode
    // encerrar o processo se o ícone da bandeja falhar ao registrar
    // (ksni sem StatusNotifierWatcher, por exemplo) — o servidor
    // segue no ar e a segunda abertura mostra a janela pelo stamp
    // de foco. Sair é sempre explícito: Sair (menu/botão), fechar
    // sem bandeja e o hook de print chamam quit_event_loop.
    // --autostart com --native: servidor + bandeja, sem janela no logon.
    if !autostart {
        let _ = app.show();
    }
    let result = slint::run_event_loop_until_quit();
    drop(watch_timer);
    drop(poll_timer);
    drop(qr_timer);
    drop(snapshot_timer);
    drop(tray);
    drop(sender);
    if let Ok(mut guard) = supervisor.lock() {
        guard.stop();
    }
    match result {
        Ok(()) => 0,
        Err(error) => {
            eprintln!("meetingpanel: janela nativa encerrou com erro: {error}");
            1
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_status() -> Value {
        json!({
            "ok": true, "version": "2.7.0", "port": 9387, "uptimeSeconds": 3661,
            "sourceLanguage": "pt",
            "lanEnabled": true, "mdnsEnabled": false, "lanBound": false,
            "updateChannel": "dev",
            "mdnsBound": false, "lanIpValid": true, "lanUrl": "",
            "activeProfileId": "p1",
            "profiles": [{"id": "p1", "name": "Banguê", "color": "#942924",
                          "congregation": {"name": "Banguê - Pacajus CE"}}],
            "operation": {"rehearsal": true},
            "overlay": {"visible": true},
            "meeting": {"type": "midweek", "year": 2026, "week": 51,
                        "dateRange": "14–20 de dezembro",
                        "publicationTitle": "Apostila", "publicationPeriod": "novembro–dezembro",
                        "fetchedAt": ""},
            "startup": {"status": "ready", "message": ""},
            "mediaDownload": {"status": "running", "percent": 42},
            "autostart": {"supported": true, "enabled": true, "active": false, "os": "linux"},
            "obs": {"enabled": true, "connected": true, "scene": "Capa", "error": ""},
            "obsConfig": {"enabled": true, "host": "127.0.0.1", "port": 4455,
                          "sceneCover": "Capa", "scenePart": "Parte",
                          "sceneHidden": "", "passwordSet": true},
            "cacheBytes": 1610612736u64, "cacheMaxBytes": 8589934592u64,
            "logLines": ["linha 1", "linha 2"]
        })
    }

    #[test]
    fn status_vm_matches_app_page_rules() {
        let vm = parse_status(&sample_status(), "pt", 9387);
        assert_eq!(vm.seal, "Rodando em 127.0.0.1:9387");
        assert_eq!(vm.air_kind, "rehearsal"); // ensaio vence "no ar"
        assert_eq!(vm.profile_name, "Banguê");
        assert_eq!(vm.week_title, "Meio de semana · Semana 51/2026");
        assert!(vm.week_detail.contains("Apostila"));
        assert_eq!(vm.uptime, "1h 1min 1s");
        assert_eq!(vm.downloads, "Baixando · 42%");
        assert_eq!(vm.cache_text, "1.5 GB / 8.0 GB");
        assert!((vm.cache_frac - 0.1875).abs() < 0.001);
        assert!(vm.lan_msg.contains("reinicie o programa para valer"));
        assert_eq!(vm.lan_btn, "Desligar rede local");
        assert_eq!(vm.mdns_btn, "Ligar descoberta automática");
        assert_eq!(vm.autostart_btn, "Ativar início automático");
        assert!(vm.autostart_msg.contains("não está ativo no sistema"));
        assert_eq!(vm.obs_msg, "Conectado ao OBS · cena: Capa.");
        assert_eq!(vm.obs_password_placeholder, "senha guardada");
        assert_eq!(vm.log_lines.len(), 2);
        assert_eq!(vm.update_channel, "dev");
    }

    #[test]
    fn status_vm_en_and_empty_week() {
        let mut data = sample_status();
        data["meeting"] = json!({"type": "", "year": 0, "week": 0});
        data["operation"] = json!({"rehearsal": false});
        let vm = parse_status(&data, "en", 9387);
        assert_eq!(vm.week_title, "No week loaded");
        assert_eq!(vm.air_text, "On air");
        assert_eq!(vm.lan_btn, "Turn off local network");
        assert_eq!(texts("en").home, "Home");
        assert_eq!(texts("pt").home, "Início");
        assert_eq!(view_title("pt", 3), "Servidor");
        assert_eq!(view_title("en", 2), "Pair phone");
    }

    #[test]
    fn lan_bound_without_ip_warns() {
        let mut data = sample_status();
        data["lanBound"] = json!(true);
        data["lanIpValid"] = json!(false);
        data["lanUrl"] = json!("http://192.168.0.10:9387/panel");
        let vm = parse_status(&data, "pt", 9387);
        assert!(vm.lan_msg.contains("192.168.0.10"));
        assert!(vm.lan_msg.contains("sem Wi-Fi/cabo"));
    }

    #[test]
    fn devices_and_update_texts() {
        let devices = parse_devices(
            &json!({"devices": [{
                "id": "abc", "name": "Celular do Andrey", "role": "operate",
                "lastSeenAt": "2026-12-19T15:04:00", "sessionExpiresAt": 1798000000
            }]}),
            "pt",
        );
        assert_eq!(devices[0].badge, "Operar");
        assert!(
            devices[0].meta.contains("visto 19/12 15:04"),
            "{}",
            devices[0].meta
        );
        assert!(devices[0].meta.contains("expira"));
        let (text, available) = update_check_text(
            &json!({"updateAvailable": true, "latestVersion": "2.8.0",
                    "currentVersion": "2.7.0", "channel": "stable",
                    "assetSize": 10485760, "publishedAt": "2026-12-20T00:00:00Z"}),
            "pt",
        );
        assert!(available);
        assert!(text.contains("Versão 2.8.0 disponível (stable)"), "{text}");
        assert!(text.contains("10.0 MB"), "{text}");
        let (text, available) = update_check_text(
            &json!({"updateAvailable": false, "currentVersion": "2.7.0", "channel": "stable"}),
            "en",
        );
        assert!(!available);
        assert!(text.contains("latest version (2.7.0)"), "{text}");
    }

    #[test]
    fn update_channel_parse_and_texts() {
        assert_eq!(valid_channel("dev"), "dev");
        assert_eq!(valid_channel("alpha"), "alpha");
        assert_eq!(valid_channel("stable"), "stable");
        assert_eq!(valid_channel("beta"), "stable");
        assert_eq!(valid_channel(""), "stable");
        let mut data = sample_status();
        data["updateChannel"] = json!("alpha");
        assert_eq!(parse_status(&data, "pt", 9387).update_channel, "alpha");
        data["updateChannel"] = json!("beta");
        assert_eq!(parse_status(&data, "pt", 9387).update_channel, "stable");
        assert!(channel_saved_text("pt", "dev").contains("Canal alterado para Teste"));
        assert!(channel_saved_text("en", "alpha").contains("Channel changed to Alpha"));
        assert_eq!(texts("pt").channel_stable, "Estável");
        assert_eq!(texts("en").channel_dev, "Testing");
        assert!(texts("pt")
            .channel_alpha_warning
            .contains("pode quebrar sem aviso"));
        assert!(texts("en").confirm_alpha_body.contains("return to Stable"));
    }

    #[test]
    fn iso_slicing_never_panics_on_foreign_text() {
        assert_eq!(iso_seen_text("2026-12-19T15:04:00"), "19/12 15:04");
        assert_eq!(iso_seen_text("2026-12-19"), "");
        assert_eq!(iso_seen_text("éééééééééééééééé"), "");
        assert_eq!(iso_seen_text("abcd-ef-ghTij:kl"), "");
        assert_eq!(iso_date_text("2026-12-20T00:00:00Z"), "20/12/2026");
        assert_eq!(iso_date_text("20/12/2026"), "");
        let devices = parse_devices(
            &json!({"devices": [{"id": "x", "name": "N", "role": "view",
                    "lastSeenAt": "éééééééééééééééé"}]}),
            "pt",
        );
        assert_eq!(devices[0].meta, "");
        assert!(qr_modules("").is_none());
        assert!(qr_modules("   ").is_none());
    }

    #[test]
    fn single_flight_claim_discards_duplicates() {
        let shared = Shared {
            generation: AtomicU64::new(0),
            state: AtomicU8::new(STATE_RUNNING),
            lang: Mutex::new("pt".into()),
            lang_choice: Mutex::new(None),
            autostart_active: Mutex::new(false),
            inflight: AtomicU32::new(0),
            sticky: Mutex::new(StickyMsgs::default()),
        };
        assert!(shared.claim(INFLIGHT_PAIR));
        assert!(!shared.claim(INFLIGHT_PAIR));
        assert!(shared.claim(INFLIGHT_SUPERVISOR));
        shared.release(INFLIGHT_PAIR);
        assert!(shared.claim(INFLIGHT_PAIR));
        assert!(shared.claim(0));
        shared.set_sticky("obs", "erro".into());
        assert_eq!(shared.sticky("obs").as_deref(), Some("erro"));
        shared.clear_sticky("obs");
        assert_eq!(shared.sticky("obs"), None);
    }

    #[test]
    fn qr_matrix_has_quiet_zone_and_finder() {
        let (total, modules) =
            qr_modules("meetingpanel://pair?host=192.168.0.10&token=abc123").unwrap();
        assert!(total >= 29);
        assert_eq!(modules.len(), total * total);
        // Zona de silêncio limpa e canto do finder escuro.
        assert!(!modules[0]);
        assert!(modules[4 * total + 4]);
    }

    #[test]
    fn close_button_matches_tray_rule_and_caption_labels() {
        assert_eq!(close_action(true), CloseAction::HideToTray);
        assert_eq!(close_action(false), CloseAction::Quit);
        assert_eq!(texts("pt").win_close, "Fechar");
        assert_eq!(texts("pt").win_close_tray, "Fechar (continua na bandeja)");
        assert_eq!(texts("pt").win_restore, "Restaurar");
        assert_eq!(texts("en").win_minimize, "Minimize");
        assert_eq!(texts("en").win_maximize, "Maximize");
        assert!(texts("en").win_close_tray.contains("tray"));
        assert!(!texts("pt").tray_close_body.is_empty());
    }

    #[test]
    fn update_progress_vm_real_percent_or_indeterminate() {
        let (visible, frac, text) = update_progress_vm(
            &json!({"phase": "downloading", "percent": 42,
                    "writtenBytes": 12 * 1048576u64, "totalBytes": 29 * 1048576u64}),
            "pt",
        );
        assert!(visible);
        assert!((frac - 0.42).abs() < 0.001);
        assert_eq!(text, "Baixando a atualização… 42% (12 MB de 29 MB)");
        // Sem total: indeterminado (-1), texto com bytes reais.
        let (visible, frac, text) = update_progress_vm(
            &json!({"phase": "downloading", "percent": null,
                    "writtenBytes": 5 * 1048576u64, "totalBytes": 0}),
            "en",
        );
        assert!(visible && frac == -1.0);
        assert_eq!(text, "Downloading the update… 5 MB");
        for phase in ["checking", "verifying", "installing"] {
            let (visible, frac, text) = update_progress_vm(&json!({"phase": phase}), "pt");
            assert!(visible && frac == -1.0 && !text.is_empty(), "{phase}");
        }
        for phase in ["idle", "done", "failed", ""] {
            let (visible, _, _) = update_progress_vm(&json!({"phase": phase}), "pt");
            assert!(!visible, "{phase}");
        }
        // Servidor antigo sem o campo: nada de barra.
        assert!(!update_progress_vm(&Value::Null, "pt").0);
    }

    #[test]
    fn fmt_bytes_scales() {
        assert_eq!(fmt_bytes(0), "0 B");
        assert_eq!(fmt_bytes(2048), "2 KB");
        assert_eq!(fmt_bytes(5 * 1048576), "5 MB");
        assert_eq!(fmt_bytes(1610612736), "1.5 GB");
    }

    fn sample_meeting_state() -> Value {
        json!({
            "meeting": {"type": "midweek", "program": [
                {"id": "p1", "title": "1. Tesouros", "duration": "10 min"},
                {"id": "p2", "title": "2. Joias", "duration": "10 min"},
                {"id": "p3", "title": "Estudo", "duration": "30 min"}]},
            "overlay": {"visible": true, "mode": "part",
                "selectedPartId": "p1", "activePartId": "p1",
                "activeSpeakerIndices": [],
                "video": {"title": "", "playing": false}},
            "operation": {"timeline": {"phase": "running",
                "activeItemId": "p1", "expectedItemId": "p2",
                "segmentElapsedSeconds": 125,
                "completedItemIds": ["opening-comments"],
                "schedule": [
                    {"id": "opening-comments", "kind": "opening", "title": "Comentários iniciais", "durationSeconds": 60},
                    {"id": "p1", "kind": "part", "title": "1. Tesouros", "durationSeconds": 600},
                    {"id": "p2", "kind": "part", "title": "2. Joias", "durationSeconds": 600},
                    {"id": "p3", "kind": "part", "title": "Estudo", "durationSeconds": 1800},
                    {"id": "missing", "kind": "placeholder", "title": "?", "durationSeconds": 0}]}},
            "timer": {"displayMode": "timer", "status": "running",
                "durationSeconds": 300, "remainingSeconds": 272,
                "elapsedSeconds": 28},
            "settings": {"nextCueBehavior": "preview"}
        })
    }

    #[test]
    fn meeting_vm_live_part_next_and_timer() {
        let vm = parse_meeting(&sample_meeting_state(), "pt");
        assert!(vm.loaded && vm.on_air);
        assert_eq!(vm.overlay, "Parte no ar");
        assert_eq!(vm.current, "1. Tesouros");
        assert!(vm.current_meta.contains("2:05"), "{}", vm.current_meta);
        assert_eq!(vm.next, "2. Joias");
        assert!(vm.next_meta.contains("10:00"), "{}", vm.next_meta);
        assert_eq!(vm.phase, "Contando");
        assert!(vm.progress.contains("1 de 4"), "{}", vm.progress);
        assert_eq!(vm.selected_id, "p1");
        assert!(vm.can_next && !vm.next_airs);
        assert_eq!(vm.timer, "4:32");
        assert!(vm.timer_running);
        assert!(vm.timer_meta.contains("Regressivo"));
    }

    #[test]
    fn meeting_vm_last_part_air_next_and_hidden() {
        let mut state = sample_meeting_state();
        state["overlay"]["visible"] = json!(false);
        state["overlay"]["selectedPartId"] = json!("p3");
        state["operation"]["timeline"]["activeItemId"] = json!("");
        state["operation"]["timeline"]["expectedItemId"] = json!("");
        state["operation"]["timeline"]["phase"] = json!("idle");
        state["settings"]["nextCueBehavior"] = json!("air");
        state["timer"]["status"] = json!("paused");
        let vm = parse_meeting(&state, "en");
        assert!(!vm.on_air);
        assert_eq!(vm.overlay, "Overlay hidden");
        assert_eq!(vm.current, "1. Tesouros"); // activePartId no overlay
        assert!(vm.next.contains("last part"), "{}", vm.next);
        assert!(!vm.can_next && vm.next_airs);
        assert!(!vm.timer_running);
        assert!(vm.timer_meta.contains("paused"));
    }

    #[test]
    fn meeting_vm_without_meeting_and_clock_format() {
        let vm = parse_meeting(&json!({"meeting": null}), "pt");
        assert!(!vm.loaded && !vm.can_next && vm.selected_id.is_empty());
        assert_eq!(vm.timer, "0:00");
        assert_eq!(fmt_clock(0), "0:00");
        assert_eq!(fmt_clock(65), "1:05");
        assert_eq!(fmt_clock(3661), "1:01:01");
        assert_eq!(fmt_clock(-5), "0:00");
        assert_eq!(texts("pt").meeting, "Reunião");
        assert_eq!(view_title("pt", 1), "Reunião");
        assert_eq!(view_title("pt", 2), "Parear celular");
    }

    #[test]
    fn prefs_roundtrip_and_migration() {
        let root = std::env::temp_dir().join(format!("mp-native-prefs-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&root);
        std::fs::create_dir_all(root.join("storage/runtime")).unwrap();
        std::fs::write(root.join("storage/runtime/native-theme.txt"), "dark").unwrap();
        let prefs = load_prefs(&root);
        assert_eq!(prefs.theme, "dark"); // migração do arquivo antigo
        assert!(!prefs.tray_notice_seen);
        save_prefs(
            &root,
            &Prefs {
                theme: "light".into(),
                lang_choice: Some("en".into()),
                font: "large".into(),
                tray_notice_seen: true,
            },
        );
        let prefs = load_prefs(&root);
        assert_eq!(prefs.theme, "light");
        assert_eq!(prefs.lang_choice.as_deref(), Some("en"));
        assert_eq!(prefs.font, "large");
        assert!(prefs.tray_notice_seen);
        let _ = std::fs::remove_dir_all(&root);
    }
}
