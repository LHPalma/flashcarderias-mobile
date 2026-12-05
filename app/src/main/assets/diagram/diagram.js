// Desenha o diagrama da ficha (Graphviz ou SVG) e avisa o app da altura (em px de CSS, que equivalem a dp).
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

  // Tira links e o que não é desenho, por garantia (a WebView não recebe toques e a página não navega).
  var clean = function (svg) {
    var bad = svg.querySelectorAll('script, foreignObject, a, [href], [xlink\\:href]');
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
    else if (kind === 'svg') drawSvg();
    else fail('tipo de diagrama desconhecido');
  } catch (e) {
    fail(e && e.message);
  }
  report();
  if (document.fonts && document.fonts.ready) document.fonts.ready.then(layout);
  window.addEventListener('resize', layout);
})();
