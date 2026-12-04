// Desenha as fórmulas da ficha e avisa o app da altura do conteúdo (em px de CSS, que equivalem a dp).
(function () {
  var options = function (display) {
    return {
      displayMode: display,
      throwOnError: false, // fórmula com erro aparece em vermelho, com o texto-fonte
      // Só o destaque da lacuna; links, imagens e outros comandos de HTML ficam bloqueados.
      trust: function (ctx) { return ctx.command === '\\htmlClass' && ctx.class === 'mk'; },
      strict: 'ignore',
      maxExpand: 1000,
    };
  };
  var nodes = document.querySelectorAll('.tex');
  for (var i = 0; i < nodes.length; i++) {
    var el = nodes[i];
    var tex = el.textContent;
    try {
      katex.render(tex, el, options(el.getAttribute('data-display') === 'true'));
    } catch (e) {
      el.textContent = tex;
    }
  }
  var report = function () {
    if (window.Lcd) window.Lcd.height(Math.ceil(document.getElementById('c').getBoundingClientRect().height));
  };
  report();
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(report);
  window.addEventListener('resize', report);
})();
