# Flashcards para Android

App de flashcards com repetição espaçada, vários decks e progresso salvo no aparelho, com visual de LCD de matriz de pontos e quatro temas (âmbar é o padrão). É a versão nativa em Kotlin, com Jetpack Compose e Room, do app web [flashcarderias](https://github.com/LHPalma/flashcarderias). As telas, o visual e a lógica de estudo são os mesmos, e os backups em JSON servem nas duas versões.

## Instalar sem compilar

A cada push, o GitHub Actions (workflow **App Android**) roda os testes e gera o APK. Abra a execução em *Actions* e baixe o artefato `flashcards-apk`. No celular, permita instalar apps de fora da Play Store e abra o `app-debug.apk`.

## Passar os dados do app web para o Android

No app web: Ajustes → **Exportar**. Mande o `.json` para o celular e, no app Android: Ajustes → **Restaurar**. O caminho inverso também funciona.

## Comandos

Precisa do JDK 21 ou mais novo (o CI usa o 25, a versão LTS atual) e do Android SDK (o Android Studio já traz os dois). Sem o Android Studio, aponte o SDK com `ANDROID_HOME` ou com um `local.properties` (`sdk.dir=...`).

```bash
./gradlew testDebugUnitTest   # testes: lógica, banco (Robolectric) e capturas de tela
./gradlew assembleDebug       # APK em app/build/outputs/apk/debug/
./gradlew installDebug        # instala num celular conectado por USB (depuração USB ligada)
```

O teste `ScreenshotTest` percorre o app com dados de exemplo e salva uma imagem de cada tela em `app/build/screenshots/`. No CI elas ficam no artefato `capturas-de-tela`.

## Como funciona

- **Repetição espaçada** (`core/Srs.kt`): por padrão, inspirada no SM-2/Anki (o FSRS é opcional, veja abaixo). Quatro respostas (Errei, Difícil, Bom, Fácil); cada botão mostra o prazo da próxima revisão, e os prazos sempre crescem nessa ordem. Uma ficha errada (1 min) ou difícil (6 min) só volta quando o prazo passa: se só sobrarem essas, a sessão mostra uma contagem regressiva, com "Estudar agora" e "Terminar por hoje" (`core/Session.kt`). Em Ajustes há dois modos para a ficha nova: **rápido** (um Bom já manda para 1 dia) e **rigoroso** (dois passos, 1 min e 10 min, como no Anki).
- **Grupos de decks** (`core/Groups.kt`): grupos aninhados na tela inicial. Dá para estudar um grupo inteiro, fechar grupos, mover decks e grupos, e apagar um grupo sem perder nada (o conteúdo sobe para o grupo de cima).
- **Anki** (`core/Anki.kt`): importa e exporta `.txt` com campos separados por tab. Um `#deck:Livros::Psicologia::Meu Livro` cria os grupos e põe o deck dentro.
- **Progresso** (`core/Stats.kt`): mapa de calor de 22 semanas, sequência de dias e métricas.
- **Dados** (`data/`): banco Room no armazenamento interno do app, que o Android não apaga para liberar espaço. O backup automático do Android (conta Google) também leva o banco. Há ainda backup e restauração nos Ajustes (em JSON; em `.zip` com as imagens, quando alguma ficha tem imagem), e um lembrete discreto quando faz tempo que você não faz backup (`core/BackupReminder.kt`).
- **Aprofundar o estudo:**
  - **Explicação / por quê:** campo opcional da ficha, mostrado no verso depois da resposta.
  - **Digitar a resposta:** opção por deck. O verso compara o que você digitou com a resposta, sem contar maiúsculas, acentos e espaços extras (`core/Answer.kt`).
  - **Estudo personalizado** (no deck): só uma tag, só as que você errou hoje ou uma revisão rápida de tudo. As duas últimas são treino e não mudam o agendamento.
  - **Fichas problemáticas:** o deck avisa quais foram erradas 6 vezes ou mais e lista só elas, para reescrever.
  - **Decks intercalados:** no "Estudar tudo" e no estudo de grupo, as fichas vêm em rodízio entre os decks (`core/Queue.kt`).
  - **Lacunas (cloze):** um texto com trechos escondidos (`{{assim}}` ou `{{c1::resposta::dica}}`, como no Anki); cada lacuna vira uma ficha (`core/Notes.kt`).
  - **Fórmulas LaTeX:** `\( … \)` no meio do texto e `\[ … \]` em destaque, como no Anki, desenhadas pelo KaTeX embutido no app (funciona sem internet; `\ce{…}` para química). O editor mostra a prévia. A WebView só desenha: o texto da ficha entra escapado e nada carrega da rede (`core/Math.kt`, `ui/components/MathText.kt`, `assets/katex`).
  - **Imagens:** "▣ Imagem" no editor traz uma foto da galeria, da câmera ou da área de transferência, com recorte e giro opcionais ("✂ Recortar / girar": arrastar os cantos e girar 90°), para a frente, o verso, o texto das lacunas ou a explicação. A imagem é girada conforme a câmera, reduzida para até 1600 px e comprimida, e fica numa pasta do app; o texto da ficha guarda `![descrição](arquivo)`. No estudo, a lupa abre a imagem em tela cheia com zoom. Para levar um deck com imagens, importar e exportar usam um `.zip` com o `.txt` do Anki e as imagens; o `<img src>` do Anki vira imagem da ficha. Imagens que nenhuma ficha usa mais são apagadas ao abrir o app (`core/Media.kt`, `data/MediaStore.kt`, `ui/components/RichText.kt`).
  - **Diagramas:** "◇ Diagrama" no editor insere um bloco de código ` ```dot ` (Graphviz), ` ```mermaid ` ou ` ```svg `, com modelos (grafo, dirigido, árvore, autômato e fluxograma no Graphviz; fluxo, sequência, estados, classes, mapa mental e pizza no Mermaid) e prévia. O desenho é feito no aparelho, sem internet: o Graphviz roda em WebAssembly (Viz.js) e o Mermaid em JavaScript, numa WebView que só mostra, segue a cor da ficha e tem lupa para tela cheia com zoom. SVG escrito à mão vira imagem, sem scripts nem links. Na lista de fichas aparece `[diagrama]`; no `.txt` do Anki o código vai como texto (`core/Diagram.kt`, `ui/components/DiagramView.kt`, `assets/diagram`).
  - **Oclusão de imagem:** um terceiro tipo de nota, ao lado de "frente e verso" e "lacunas". Escolhe-se a imagem (com recorte e giro) e arrasta-se sobre ela para cobrir regiões. Cada região vira uma ficha; regiões com o mesmo número viram uma ficha só, e cada uma pode ter a resposta escrita. Na pergunta, a região da vez fica coberta com "?", e as outras também ficam cobertas se "esconder as outras regiões" estiver ligado. No verso, a região aparece contornada, com a resposta. A lupa abre em tela cheia com as regiões. As regiões ficam na nota (`masks`, banco v10) e vão no backup; no `.txt` do Anki cada ficha sai com o texto dela (`core/Occlusion.kt`, `ui/screens/OcclusionEditor.kt`, `ui/components/OcclusionView.kt`).
  - **Demonstrações:** no deck, uma lista à parte das fichas. Cada demonstração é percorrida passagem a passagem: escolhe-se a próxima linha entre alternativas e ela entra na demonstração. Errou, continua na mesma passagem (com o porquê, se houver); ao sair, retoma de onde parou; no fim, mostra o que não saiu de primeira. Escreve-se em texto: o enunciado e, por passagem, `# pergunta`, `+ linha certa`, `- linha errada` e `? por quê`, com fórmulas `\( … \)`. Ao terminar, a demonstração inteira ganha uma data de revisão: sem erro, em 3 dias e depois cada vez mais longe (2,5×); com poucos erros (até um terço das passagens), em 1 dia e depois pouco mais longe (1,2×); com mais, no dia seguinte. Refazer antes da data só adianta a revisão, e a prova do deck é respeitada. A lista mostra o que revisar hoje, e o botão no deck conta quantas são; elas não entram na contagem da tela inicial nem no lembrete diário. Vão no backup; não vão no `.txt` do Anki (`core/Proof.kt`, `ui/screens/ProofScreens.kt`, banco v12).
  - **"Não sei":** na frente da ficha, ao lado de "Mostrar resposta" (tecla N). Vira a ficha no modo aprender: a resposta e a explicação da ficha em destaque, e um botão só, "Entendi, próxima". Agenda como Errei e fica marcado no histórico, para separar "esqueci" de "nunca soube" (no deck e no Progresso). Ficha sem explicação: escreva uma ali mesmo, sem precisar de chave; com chave da API, "Explicar com IA" também, e a explicação só fica na ficha se você tocar em "Guardar na ficha" (`ai/Explainer.kt`, `core/AiExplain.kt`).
  - **Ficha invertida:** opção do editor que cria também a ficha verso → frente.
  - **Fichas irmãs:** a invertida e as outras lacunas de um texto ficam para outro dia, para uma não entregar a resposta da outra (ajuste "Fichas da mesma nota").
  - **Retenção real, previsão e tempo** (no Progresso): retenção por deck e por tag nos últimos 30 dias, revisões previstas para os próximos 30 dias e tempo de resposta (média, sessão de hoje, fichas mais lentas) (`core/Insights.kt`).
  - **"Acertei, mas chutei":** um acerto de chute agenda como Difícil e não conta como lembrar na retenção.
  - **Modo prova:** com a data da prova num deck, os intervalos apertam para tudo ser revisto antes dela e as novas são distribuídas pelos dias que faltam (`core/Exam.kt`).
  - **FSRS (opcional):** o algoritmo do Anki moderno, com meta de retenção ajustável; ao ligar, as fichas são calibradas pelo histórico (`core/Fsrs.kt`).
  - **Gerar fichas com IA (opcional):** no deck, "Gerar com IA" cria sugestões a partir de um texto colado ou de um PDF, usando o Claude (API da Anthropic) com a sua chave, informada nos Ajustes. Você revisa cada sugestão antes de salvar. A chave fica só no aparelho (fora dos backups), e o material só é enviado quando você toca em Gerar (`ai/CardGenerator.kt`).
  - **Lembrete diário:** notificação no horário escolhido, quando há fichas para revisar (`reminder/`).
- **Extras nativos:** vibração leve ao responder e atalhos de teclado físico no estudo (espaço ou Enter vira a ficha, 1 a 4 respondem).

## Organização

- `core/`: lógica pura, sem Android, com testes em `src/test/.../core`.
- `data/`: entidades e consultas do Room (`Entities.kt`, `Dao.kt`) e o `Repository.kt`. As entidades também são o formato do backup em JSON, com os mesmos nomes de campo do app web. Uma **nota** (lacunas, invertida) gera várias fichas; as fichas guardam frente e verso já prontos, então o app web consegue estudá-las como fichas comuns.
- `reminder/`: lembrete diário (WorkManager e notificação).
- `ai/`: geração de fichas com o SDK Java oficial da Anthropic (modelo Claude Opus 5.5, saída estruturada em JSON, fallback no servidor se o modelo recusar). Os testes usam um servidor falso no lugar da API.
- `ui/`: tema LCD (`theme/`), peças repetidas (`components/`: teclas, painéis, números de LCD, janelas) e as telas (`screens/`), cada uma com seu ViewModel.

As fontes (VT323, Share Tech Mono e Doto) estão em `app/src/main/res/font/`, sob a licença SIL Open Font License (`fonts-OFL.txt`).
