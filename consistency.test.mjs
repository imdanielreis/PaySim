import assert from 'node:assert/strict';
import { test } from 'node:test';
import { existsSync, readFileSync, readdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { runInNewContext } from 'node:vm';

const read = path => readFileSync(path, 'utf8');
const docs = 'docs/decisions';
const adrs = readdirSync(docs).filter(name => name.startsWith('ADR-')).sort();
const blog = process.env.BLOG_DIR;
const posts = blog && join(blog, 'src/content/blog');
const html = read('src/main/resources/public/index.html');
const readmes = ['README-pt.md', 'README.md'];
const page = runInNewContext(html.slice(html.indexOf('function median('), html.indexOf('async function dbAction(')) +
  '\n({median, summarize, renderResults})', {document: {createElement: () => ({})}});

function checkLinks(file) {
  for (const [, href] of read(file).matchAll(/\]\(([^)]+)\)/g)) {
    if (href.startsWith('http://localhost')) continue;
    const path = href.replace('https://github.com/imdanielreis/paysim/blob/main/', '');
    if (path.startsWith('/blog/')) {
      assert.ok(existsSync(join(posts, path.split('/')[2] + '.md')), href);
    } else if (!path.startsWith('https://')) {
      assert.ok(existsSync(path !== href ? path : resolve(dirname(file), path)), file + ' → ' + href);
    }
  }
}

test('README, índice e decisões apontam para os laboratórios e os artigos', () => {
  assert.equal(adrs.length, 5);
  for (const file of [...readmes, docs + '/README.md', docs + '/csv-jdbc.md', ...adrs.map(a => join(docs, a))]) {
    checkLinks(file);
  }
  for (const adr of adrs) {
    const url = read(join(docs, adr)).match(/https:\/\/imdanielreis.dev\/blog\/[\w-]+\//)?.[0];
    for (const file of [...readmes, docs + '/README.md']) {
      assert.ok(read(file).includes(adr) && (!url || read(file).includes(url)), file + ' → ' + adr);
    }
  }
});

test('preparação e execução são somadas antes da mediana', () => {
  const rows = [[1,20],[2,10],[30,1]].map(([setupMs,durationMs]) => [{setupMs,durationMs}]);
  const [r] = page.summarize(rows);
  assert.equal(r.totalMs, 21);
  assert.equal(r.durationMs, 10);
  assert.equal(r.setupMs, 2);
});

test('tempos comparáveis têm razão correta, listas divergentes não têm vencedor', () => {
  const out = {prepend(note) {this.note = note.textContent}};
  function render(count, category) {
    const rows = [5,count].map((itemsProcessed,i) => ({
      category, itemsProcessed, durationMs: i ? 1 : 3, throughputPerSec: i ? 3000 : 1666, setupMs: 0
    }));
    page.renderResults(out, page.summarize([rows]));
  }
  render(5, 'csv-read');
  assert.match(out.innerHTML, /3.0x vs pior/);
  for (const n of [3,5]) {
    render(n, 'csv-divergent');
    assert.match(out.note, /Resultados diferentes/);
    assert.doesNotMatch(out.innerHTML, /winner-pill|x vs pior/);
  }
});

function load(file) {
  const [header,...lines] = read(join(docs,file)).trim().split(/\r?\n/);
  const keys = header.split(',');
  return lines.map(line => {
    const values = line.split(',').map(v => v.replaceAll('"',''));
    assert.equal(values.length,keys.length);
    return Object.fromEntries(keys.map((key,i)=>[key,values[i]]));
  });
}

const rows = [...load('measurements.csv'), ...load('csv-jdbc-measurements.csv')];
const groups = new Map();
for (const row of rows) {
  const key = [row.experiment,row.target_or_limit ?? row.limit,row.variant].join('/');
  if (!groups.has(key)) groups.set(key,[]);
  groups.get(key).push(row);
}

function fmt(value, digits, lang = 'pt-BR') {
  return value.toLocaleString(lang, {minimumFractionDigits: digits, maximumFractionDigits: digits}) + ' ms';
}

function checkMetrics(text, id, lang = 'pt-BR', summary = false) {
  const experiment = ['collections','concurrency','db-connection','db-insert','csv-read'][id];
  const digits = id < 2 ? 3 : 2;
  const tables = text.split('\n').filter(line => line.startsWith('|'));
  const data = [...groups.values()].filter(group => group[0].experiment === experiment);
  assert.equal(data.length,[9,9,2,2,6][id]);
  for (const group of data) {
    assert.deepEqual(group.map(r=>r.round),['0','1','2','3','4','5']);
    const first = group[0];
    const values = group.slice(1);
    const mid = fn => fmt(page.median(values.map(fn)),digits,lang);
    const total = mid(r=>Number(r.duration_ms)+Number(r.setup_ms));
    const key = first.target_or_limit ?? first.limit;
    const expected = id === 0 ? 200 : id === 1 ? 100000 : Number(key);
    assert.ok(group.every(r => +r.items === expected));
    if (id === 0 && !summary && key !== 'last') continue;
    const line = tables.find(l=>l.includes(total) &&
      !(id === 0 && summary && /^\| (ArrayList|LinkedList|HashMap) /.test(l)));
    assert.ok(line, experiment+' '+key+' '+first.variant+' '+total);
    if (id === 1) {
      const column = first.variant.startsWith('Platform') ? 4 : first.variant.startsWith('Virtual') ? 5 : 3;
      assert.equal(line.split('|')[column].trim(),total);
      assert.ok(line.startsWith('| '+key+' | '+Math.min(40, +key)+' |'));
    }
    if (id === 0 && summary) {
      const column = ['ArrayList','LinkedList','HashMap'].indexOf(first.variant) + 2;
      assert.equal(line.split('|')[column].trim(),total);
    }
    if (id === 0 && key === 'last' && !summary) assert.ok(line.includes(first.variant));
    if (!summary && +first.setup_ms > 0) {
      assert.ok(line.includes(mid(r=>+r.setup_ms)) && line.includes(mid(r=>+r.duration_ms)),line);
    }
  }
}

for (const [id, adr] of adrs.entries()) {
  const decision = read(join(docs,adr));
  test(adr + ' e READMEs conferem com as rodadas sem aquecimento', () => {
    checkMetrics(decision,id);
    checkMetrics(read(readmes[0]),id,'pt-BR',true);
    checkMetrics(read(readmes[1]),id,'en-US',true);
  });
  test('Artigo, links e imagens de ' + adr, {skip: !blog}, () => {
    const matches = readdirSync(posts).filter(name => name.startsWith('paysim-') && read(join(posts,name)).includes(adr));
    assert.equal(matches.length,1,adr);
    const slug = matches[0].slice(0,-3);
    const file = join(posts,slug+'.md');
    const post = read(file);
    const draft = /^draft: true$/m.test(post);
    const url = 'https://imdanielreis.dev/blog/'+slug+'/';
    for (const doc of [...readmes,docs+'/README.md',join(docs,adr)]) {
      assert.equal(read(doc).includes(url),!draft,doc+' → '+slug);
    }
    const panel = decision.match(/PaySim, painel (\d)/)[1];
    const panelHtml = html.split('<h2>' + panel + '.')[1].split('</section>')[0];
    for (const label of [['Buscas'],['140 lotes'],['Direta vs Pool'],['Chave duplicada na 3ª linha'],['Com dados inválidos']][id]) {
      assert.ok(panelHtml.includes(label), label);
    }
    const java = [...post.matchAll(/blob\/main\/(src\/main\/java\/[^)]+\.java)/g)]
      .map(match => read(match[1])).join(' ').replace(/\s+/g,' ');
    for (const [,snippet] of post.matchAll(/```java\n([\s\S]*?)```/g)) {
      if (!snippet.includes('import ')) assert.ok(java.includes(snippet.trim().replace(/\s+/g,' ')),snippet);
    }
    checkLinks(file);
    checkMetrics(post,id);
    if (id === 0) checkMetrics(post,id,'pt-BR',true);
    assert.ok(post.includes(adr));
    const hero = post.match(/^heroImage: "(.+)"/m)[1];
    assert.ok(existsSync(resolve(posts,hero)));
    assert.match(post,/^heroAlt: ".+"/m);
    const illustrations = [...post.matchAll(/!\[.+?\]\((.+?)\)/g)];
    assert.equal(illustrations.length,1);
    assert.notEqual(illustrations[0][1],hero);
    const output = join(blog,'dist/blog',slug,'index.html');
    if (existsSync(join(blog,'dist/blog'))) {
      for (const file of ['index.html','blog/index.html','rss.xml','sitemap-0.xml']) {
        assert.equal(read(join(blog,'dist',file)).includes('/blog/'+slug+'/'),!draft,file+' → '+slug);
      }
      assert.equal(existsSync(output),!draft,slug);
      if (draft) return;
      const images = [...read(output).matchAll(/<img [^>]*?src="[^"]*?(paysim-[\w-]+)\./g)];
      assert.deepEqual(images.map(m=>m[1]),[hero,illustrations[0][1]].map(path=>path.split('/').pop().split('.')[0]));
    }
  });
}
