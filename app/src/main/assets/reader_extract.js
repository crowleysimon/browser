(function () {
  try {
    var doc = document.cloneNode(true);
    var article = new Readability(doc).parse();
    if (!article) return "null";
    return JSON.stringify({
      title: article.title,
      byline: article.byline,
      siteName: article.siteName,
      content: article.content,
      textContent: article.textContent,
      length: article.length
    });
  } catch (e) {
    return "null";
  }
})();
