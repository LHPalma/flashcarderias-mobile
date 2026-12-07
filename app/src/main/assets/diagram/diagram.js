// Desenha o diagrama da ficha (Graphviz, Mermaid ou SVG) e avisa o app da altura (em px de CSS, que equivalem a dp).
// O código vem escapado no <pre id="src">; nada aqui carrega da rede, e o SVG pronto não tem links nem scripts.
(function () {
  var body = document.body;
  var box = document.getElementById('c');
  var source = document.getElementById('src').textContent;
  var kind = body.getAttribute('data-kind');
  var color = body.getAttribute('data-color');
  var maxHeight = parseFloat(body.getAttribute('data-max-height')) || 0; // 0: sem limite
  var fit = body.getAttribute('data-fit') === 'true'; // tela cheia: ocupa a tela, ampliando se for pequeno
  var drawn = null; // { el, w, h }: elemento desenhado e tamanho natural

  var report = function () {
    if (window.Lcd) window.Lcd.height(Math.ceil(box.getBoundingClientRect().height));
  };

  // Ajusta o desenho à largura da ficha (e à altura máxima), sem ampliar além do tamanho natural (só na tela cheia).
  var layout = function () {
    if (drawn) {
      var maxW = box.clientWidth || window.innerWidth;
      var maxH = fit ? window.innerHeight : maxHeight || Infinity;
      var scale = Math.min(maxW / drawn.w, maxH / drawn.h, fit ? 4 : 1);
      drawn.el.style.width = Math.floor(drawn.w * scale) + 'px';
      drawn.el.style.height = Math.floor(drawn.h * scale) + 'px';
    }
    report();
  };

  var show = function (el, w, h) {
    box.textContent = '';
    box.appendChild(el);
    if (!w && el.width && el.width.baseVal) { w = el.width.baseVal.value; h = el.height.baseVal.value; } // já na página
    drawn = { el: el, w: w || 300, h: h || 150 };
    layout();
  };

  var fail = function (message) {
    box.textContent = '';
    box.className = 'err';
    var title = document.createElement('div');
    title.className = 'msg';
    title.textContent = 'Diagrama com erro: ' + String(message || 'não deu para desenhar').trim();
    var code = document.createElement('pre');
    code.textContent = source;
    box.appendChild(title);
    box.appendChild(code);
    drawn = null;
    report();
  };

  // Tira links e o que não é desenho, por garantia (a WebView não recebe toques e a página não navega). O Mermaid
  // escreve os rótulos em HTML dentro de <foreignObject> (já limpos por ele, no modo 'strict'): com [keepHtml], ficam.
  var clean = function (svg, keepHtml) {
    var bad = svg.querySelectorAll(keepHtml ? 'script, a, [href], [xlink\\:href]' : 'script, foreignObject, a, [href], [xlink\\:href]');
    for (var i = 0; i < bad.length; i++) {
      var el = bad[i];
      if (el.tagName.toLowerCase() === 'a') {
        while (el.firstChild) el.parentNode.insertBefore(el.firstChild, el);
        el.parentNode.removeChild(el);
      } else if (/^(script|foreignobject)$/i.test(el.tagName)) {
        el.parentNode.removeChild(el);
      } else {
        el.removeAttribute('href');
        el.removeAttributeNS('http://www.w3.org/1999/xlink', 'href');
      }
    }
    var all = svg.querySelectorAll('*');
    for (var j = 0; j < all.length; j++) {
      var attrs = all[j].attributes;
      for (var k = attrs.length - 1; k >= 0; k--) if (/^on/i.test(attrs[k].name)) all[j].removeAttribute(attrs[k].name);
    }
    return svg;
  };

  var drawDot = function () {
    var font = 'Courier'; // o Graphviz conhece as medidas da Courier; na tela, a fonte é a do app (CSS)
    Viz.instance().then(function (viz) {
      var svg = viz.renderSVGElement(source, {
        graphAttributes: { bgcolor: 'transparent', color: color, fontcolor: color, fontname: font },
        nodeAttributes: { color: color, fontcolor: color, fontname: font },
        edgeAttributes: { color: color, fontcolor: color, fontname: font },
      });
      clean(svg);
      show(svg);
    }).catch(function (e) {
      fail(e && e.message);
    });
  };

  // A cor da ficha com outra opacidade (para preencher formas sem esconder o fundo da ficha).
  var tint = function (alpha) {
    var m = color.match(/rgba?\(([^,]+),([^,]+),([^,)]+)/);
    return m ? 'rgba(' + m[1].trim() + ', ' + m[2].trim() + ', ' + m[3].trim() + ', ' + alpha + ')' : color;
  };

  var drawMermaid = function () {
    var font = getComputedStyle(body).fontFamily;
    var none = 'rgba(0, 0, 0, 0)';
    var fill = tint(0.1);
    var vars = {};
    for (var n = 0; n < 12; n++) { vars['cScale' + n] = fill; vars['cScaleLabel' + n] = color; vars['cScaleInv' + n] = color; }
    var pies = [0.55, 0.3, 0.15, 0.42, 0.22, 0.08];
    for (var q = 1; q <= 12; q++) vars['pie' + q] = tint(pies[(q - 1) % pies.length]);
    var style = document.createElement('style');
    // Linhas do mapa mental usam a cor de cada seção: aqui, todas na cor da ficha; o centro, como os outros nós.
    // Rótulo de seta sem caixa cinza.
    style.textContent = '#c svg [class*="section-edge"], #c svg .mindmap-edges path { stroke: ' + color + ' !important; }' +
      '#c svg .edgeLabel, #c svg .edgeLabel p, #c svg .labelBkg { background-color: transparent !important; }' +
      '#c svg .edgeLabel rect { fill: transparent !important; }' +
      '#c svg .section-root circle, #c svg .section-root rect, #c svg .section-root path { fill: ' + fill + ' !important; }' +
      '#c svg .section-root text, #c svg .section-root span { fill: ' + color + ' !important; color: ' + color + ' !important; }';
    document.head.appendChild(style);
    mermaid.initialize({
      startOnLoad: false,
      securityLevel: 'strict', // rótulos sem HTML perigoso, sem cliques nem links
      suppressErrorRendering: true,
      theme: 'base',
      fontFamily: font,
      themeVariables: Object.assign(vars, {
        fontFamily: font,
        fontSize: getComputedStyle(body).fontSize,
        background: none,
        primaryColor: fill,
        secondaryColor: none,
        tertiaryColor: none,
        mainBkg: fill,
        clusterBkg: none,
        noteBkgColor: none,
        primaryTextColor: color,
        secondaryTextColor: color,
        tertiaryTextColor: color,
        textColor: color,
        titleColor: color,
        nodeTextColor: color,
        primaryBorderColor: color,
        secondaryBorderColor: color,
        tertiaryBorderColor: color,
        clusterBorder: color,
        noteBorderColor: color,
        noteTextColor: color,
        lineColor: color,
        signalColor: color,
        signalTextColor: color,
        actorBkg: none,
        actorBorder: color,
        actorTextColor: color,
        actorLineColor: color,
        labelBoxBkgColor: none,
        labelBoxBorderColor: color,
        labelTextColor: color,
        loopTextColor: color,
        edgeLabelBackground: none,
        stateBkg: none,
        stateBorder: color,
        transitionColor: color,
        transitionLabelColor: color,
        specialStateColor: color,
        innerEndBackground: color,
        classText: color,
        pieStrokeColor: color,
        pieOuterStrokeColor: color,
        pieTitleTextColor: color,
        pieSectionTextColor: color,
        pieLegendTextColor: color,
        stateLabelColor: color,
        compositeBackground: none,
        compositeTitleBackground: none,
        altBackground: none,
        labelColor: color,
        labelBackground: none,
      }),
    });
    mermaid.render('m' + Date.now(), source).then(function (out) {
      var t = document.createElement('template');
      t.innerHTML = out.svg;
      var svg = t.content.querySelector('svg');
      if (!svg) return fail();
      clean(svg, true);
      // O Mermaid desenha com largura 100% e max-width; o tamanho natural é o do viewBox.
      var vb = svg.viewBox && svg.viewBox.baseVal;
      svg.removeAttribute('width');
      svg.removeAttribute('height');
      svg.style.maxWidth = '';
      show(svg, vb && vb.width, vb && vb.height);
    }).catch(function (e) {
      fail(e && (e.message || e.str));
    });
  };

  // SVG escrito à mão: vira imagem (<img>), que não roda script nem carrega nada de fora.
  var drawSvg = function () {
    // Sem xmlns (comum em SVG escrito à mão), o navegador não lê como SVG: o app coloca.
    var code = /<svg\b[^>]*\bxmlns\s*=/.test(source) ? source : source.replace(/<svg\b/, '<svg xmlns="http://www.w3.org/2000/svg"');
    var doc = new DOMParser().parseFromString(code, 'image/svg+xml');
    var svg = doc.documentElement;
    if (doc.getElementsByTagName('parsererror').length || svg.tagName.toLowerCase() !== 'svg') return fail('SVG inválido');
    var style = svg.getAttribute('style') || '';
    if (!/(^|;)\s*color\s*:/.test(style)) svg.setAttribute('style', 'color: ' + color + '; ' + style); // currentColor segue a ficha
    clean(svg);
    var vb = (svg.getAttribute('viewBox') || '').split(/[\s,]+/).map(parseFloat);
    var w = parseFloat(svg.getAttribute('width'));
    var h = parseFloat(svg.getAttribute('height'));
    if (!w && vb[2] > 0 && vb[3] > 0) { w = 2000; h = 2000 * vb[3] / vb[2]; } // só viewBox: ocupa a largura toda
    if (w && !h && vb[2] > 0) h = w * vb[3] / vb[2];
    var img = new Image();
    img.alt = '';
    img.onload = function () { show(img, w || img.naturalWidth, h || img.naturalHeight); };
    img.onerror = function () { fail('SVG inválido'); };
    img.src = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(new XMLSerializer().serializeToString(svg));
  };

  try {
    if (kind === 'dot') drawDot();
    else if (kind === 'mermaid') drawMermaid();
    else if (kind === 'svg') drawSvg();
    else fail('tipo de diagrama desconhecido');
  } catch (e) {
    fail(e && e.message);
  }
  report();
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(layout);
  window.addEventListener('resize', layout);
})();
