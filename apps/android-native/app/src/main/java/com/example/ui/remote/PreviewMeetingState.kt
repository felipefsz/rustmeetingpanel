package com.example.ui.remote

import com.example.core.RemoteState
import org.json.JSONArray
import org.json.JSONObject

/**
 * Estado ilustrativo local usado exclusivamente no Modo Prévia solicitado pelo usuário,
 * permitindo inspecionar todas as abas (Início, Linha do tempo, Mídias, Partes e Mais),
 * barra "No ar", cartões, tipografia e temas sem um PC conectado na rede.
 */
fun buildPreviewRemoteState(english: Boolean): RemoteState {
  val dateRange = if (english) "Dec 21–27" else "21–27 de dez."
  val pubLabel = if (english) "Midweek Meeting" else "Reunião do Meio de Semana"
  val reading = if (english) "ISAIAH 14–16" else "ISAÍAS 14–16"
  val treasuresSec = if (english) "Treasures From God's Word" else "Tesouros da Palavra de Deus"
  val ministrySec = if (english) "Apply Yourself to the Field Ministry" else "Faça Seu Melhor no Ministério"
  val lifeSec = if (english) "Living as Christians" else "Nossa Vida Cristã"

  val p1Title = if (english) "Stay Loyal When Facing Pressure" else "Mantenha a lealdade sob pressão"
  val p2Title = if (english) "Spiritual Gems" else "Joias espirituais"
  val p3Title = if (english) "Bible Reading" else "Leitura da Bíblia"
  val p4Title = if (english) "Starting a Conversation" else "Iniciando conversas"
  val p5Title = if (english) "Following Up" else "Cultivando o interesse"
  val p6Title = if (english) "Local Needs" else "Necessidades locais"
  val p7Title = if (english) "Congregation Bible Study" else "Estudo bíblico de congregação"

  val songOpenTitle = if (english) "Song 45 · The Meditation of My Heart" else "Cântico 45 · Os pensamentos do meu coração"
  val songMidTitle = if (english) "Song 89 · Listen, Obey, and Be Blessed" else "Cântico 89 · Escute, obedeça e seja abençoado"
  val songEndTitle = if (english) "Song 120 · Imitate Their Faith" else "Cântico 120 · Imite a fé que eles tiveram"

  val root =
    JSONObject()
      .put("version", 1)
      .put("revision", 42)
      .put("language", if (english) "en" else "pt")
      .put("activeProfileId", "preview-main")
      .put(
        "profiles",
        JSONArray()
          .put(
            JSONObject()
              .put("id", "preview-main")
              .put("name", if (english) "Central" else "Central")
              .put("color", "#2A6B77")
              .put("congregation", JSONObject().put("name", if (english) "Central Congregation" else "Congregação Central"))
          )
          .put(
            JSONObject()
              .put("id", "preview-north")
              .put("name", if (english) "North Group" else "Grupo Norte")
              .put("color", "#942924")
              .put("congregation", JSONObject().put("name", if (english) "North View" else "Vista Norte"))
          ),
      )
      .put(
        "meeting",
        JSONObject()
          .put("type", "midweek")
          .put("year", 2026)
          .put("week", 52)
          .put("dateRange", dateRange)
          .put("bibleReading", reading)
          .put("language", if (english) "en" else "pt")
          .put(
            "publication",
            JSONObject()
              .put("label", pubLabel)
              .put("title", pubLabel)
              .put("editorialColor", "#2A6B77")
              .put(
                "theme",
                JSONObject()
                  .put("title", "#1F4B54")
                  .put("line", "#2A6B77")
                  .put("accent", "#2A6B77")
                  .put("lineSoft", "#CFE0E3")
                  .put("accentSoft", "#E6F1F3")
                  .put("soft", "#F2F7F8"),
              ),
          )
          .put(
            "program",
            JSONArray()
              .put(
                JSONObject()
                  .put("id", "p1")
                  .put("number", 1)
                  .put("title", p1Title)
                  .put("section", treasuresSec)
                  .put("sectionKey", "treasures")
                  .put("duration", "10 min")
                  .put("detail", if (english) "Discuss the main lessons from this week's chapters." else "Destaque as principais lições dos capítulos da semana.")
              )
              .put(
                JSONObject()
                  .put("id", "p2")
                  .put("number", 2)
                  .put("title", p2Title)
                  .put("section", treasuresSec)
                  .put("sectionKey", "treasures")
                  .put("duration", "10 min")
                  .put("detail", if (english) "Audience participation on selected verses." else "Comentários da assistência sobre versículos selecionados.")
              )
              .put(
                JSONObject()
                  .put("id", "p3")
                  .put("number", 3)
                  .put("title", p3Title)
                  .put("section", treasuresSec)
                  .put("sectionKey", "treasures")
                  .put("duration", "4 min")
                  .put("detail", reading)
              )
              .put(
                JSONObject()
                  .put("id", "p4")
                  .put("number", 4)
                  .put("title", p4Title)
                  .put("section", ministrySec)
                  .put("sectionKey", "ministry")
                  .put("duration", "3 min")
                  .put("detail", if (english) "House to house demonstration." else "Demonstração de casa em casa.")
              )
              .put(
                JSONObject()
                  .put("id", "p5")
                  .put("number", 5)
                  .put("title", p5Title)
                  .put("section", ministrySec)
                  .put("sectionKey", "ministry")
                  .put("duration", "4 min")
                  .put("detail", if (english) "Informal witnessing follow-up." else "Continuação de conversa informal.")
              )
              .put(
                JSONObject()
                  .put("id", "p6")
                  .put("number", 6)
                  .put("title", p6Title)
                  .put("section", lifeSec)
                  .put("sectionKey", "life")
                  .put("duration", "15 min")
                  .put("detail", if (english) "Encouraging reminders for the congregation." else "Lembretes práticos para a congregação.")
              )
              .put(
                JSONObject()
                  .put("id", "p7")
                  .put("number", 7)
                  .put("title", p7Title)
                  .put("section", lifeSec)
                  .put("sectionKey", "life")
                  .put("duration", "30 min")
                  .put("detail", if (english) "Review paragraph by paragraph." else "Consideração parágrafo por parágrafo.")
              ),
          )
          .put(
            "openingSong",
            JSONObject()
              .put("id", "s-open")
              .put("sourceId", "s-45")
              .put("number", 45)
              .put("occurrence", 1)
              .put("title", songOpenTitle)
              .put("duration", "3:12"),
          )
          .put(
            "songs",
            JSONArray()
              .put(JSONObject().put("id", "s-45").put("number", 45).put("occurrence", 1).put("title", songOpenTitle).put("duration", "3:12"))
              .put(JSONObject().put("id", "s-89").put("number", 89).put("occurrence", 2).put("title", songMidTitle).put("duration", "3:28"))
              .put(JSONObject().put("id", "s-120").put("number", 120).put("occurrence", 3).put("title", songEndTitle).put("duration", "3:05")),
          )
          .put(
            "mediaLibrary",
            JSONArray()
              .put(
                JSONObject()
                  .put("id", "m1")
                  .put("sourceId", "m1")
                  .put("title", if (english) "Weekly Artwork · Isaiah" else "Ilustração da semana · Isaías")
                  .put("partTitle", p1Title)
                  .put("sectionKey", "treasures")
                  .put("type", "image")
                  .put("url", "preview://image-1")
                  .put("available", true)
              )
              .put(
                JSONObject()
                  .put("id", "m2")
                  .put("sourceId", "m2")
                  .put("title", if (english) "Starting a Conversation Video" else "Vídeo · Iniciando conversas")
                  .put("partTitle", p4Title)
                  .put("sectionKey", "ministry")
                  .put("type", "video")
                  .put("url", "preview://video-1")
                  .put("durationSeconds", 142)
                  .put("available", true)
              )
              .put(
                JSONObject()
                  .put("id", "m3")
                  .put("sourceId", "m3")
                  .put("title", if (english) "Study Illustration" else "Imagem de estudo")
                  .put("partTitle", p7Title)
                  .put("sectionKey", "life")
                  .put("type", "image")
                  .put("url", "preview://image-2")
                  .put("available", false)
              ),
          ),
      )
      .put(
        "overlay",
        JSONObject()
          .put("visible", true)
          .put("mode", "part")
          .put("coverDisplay", "cover-yeartext")
          .put("selectedPartId", "p2")
          .put("activePartId", "p1")
          .put(
            "speakers",
            JSONArray()
              .put(
                JSONObject()
                  .put("name", if (english) "Daniel Silva" else "Daniel Silva")
                  .put("description", if (english) "Chairman" else "Presidente")
                  .put("showDescription", true)
              )
              .put(
                JSONObject()
                  .put("name", if (english) "Lucas Ferreira" else "Lucas Ferreira")
                  .put("description", p1Title)
                  .put("showDescription", true)
              ),
          )
          .put("activeSpeakerIndices", JSONArray()),
      )
      .put(
        "timer",
        JSONObject()
          .put("displayMode", "timer")
          .put("status", "paused")
          .put("durationSeconds", 600)
          .put("remainingSeconds", 428)
          .put("elapsedSeconds", 172),
      )
      .put(
        "operation",
        JSONObject()
          .put("rehearsal", false)
          .put(
            "timeline",
            JSONObject()
              .put("phase", "running")
              .put("sessionId", "preview-session")
              .put("activeItemId", "seg-p1")
              .put("expectedItemId", "seg-p2")
              .put("segmentElapsedSeconds", 172)
              .put("elapsedSeconds", 370)
              .put("completedSeconds", 252)
              .put("actualCompletedSeconds", 240)
              .put("completedItemIds", JSONArray().put("seg-open-song").put("opening-comments"))
              .put(
                "schedule",
                JSONArray()
                  .put(JSONObject().put("id", "pre-meeting-timer").put("kind", "timer").put("title", if (english) "Countdown" else "Temporizador").put("sectionKey", "timer").put("durationSeconds", 300).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-open-song").put("kind", "song").put("title", songOpenTitle).put("sectionKey", "song").put("number", 45).put("occurrence", 1).put("durationSeconds", 192).put("durationKnown", true))
                  .put(JSONObject().put("id", "opening-comments").put("kind", "opening").put("title", if (english) "Opening Comments" else "Comentários iniciais").put("sectionKey", "treasures").put("durationSeconds", 60).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-p1").put("kind", "part").put("partId", "p1").put("title", p1Title).put("sectionKey", "treasures").put("durationSeconds", 600).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-p2").put("kind", "part").put("partId", "p2").put("title", p2Title).put("sectionKey", "treasures").put("durationSeconds", 600).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-p3").put("kind", "part").put("partId", "p3").put("title", p3Title).put("sectionKey", "treasures").put("durationSeconds", 240).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-p4").put("kind", "part").put("partId", "p4").put("title", p4Title).put("sectionKey", "ministry").put("durationSeconds", 180).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-p5").put("kind", "part").put("partId", "p5").put("title", p5Title).put("sectionKey", "ministry").put("durationSeconds", 240).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-mid-song").put("kind", "song").put("title", songMidTitle).put("sectionKey", "song").put("number", 89).put("occurrence", 2).put("durationSeconds", 208).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-p6").put("kind", "part").put("partId", "p6").put("title", p6Title).put("sectionKey", "life").put("durationSeconds", 900).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-p7").put("kind", "part").put("partId", "p7").put("title", p7Title).put("sectionKey", "life").put("durationSeconds", 1800).put("durationKnown", true))
                  .put(JSONObject().put("id", "closing-comments").put("kind", "closing").put("title", if (english) "Concluding Comments" else "Comentários finais").put("sectionKey", "life").put("durationSeconds", 180).put("durationKnown", true))
                  .put(JSONObject().put("id", "seg-end-song").put("kind", "song").put("title", songEndTitle).put("sectionKey", "song").put("number", 120).put("occurrence", 3).put("durationSeconds", 185).put("durationKnown", true)),
              ),
          ),
      )
      .put(
        "settings",
        JSONObject()
          .put("sourceLanguage", if (english) "en" else "pt")
          .put("coverDisplayMode", "cover-yeartext")
          .put("timelineEnabled", true)
          .put("timelineOpeningSeconds", 300),
      )
  return RemoteState.parse(root)
}
