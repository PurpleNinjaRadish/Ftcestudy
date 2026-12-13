/* Help renderer: turns the help pages (docs/wiki/*.md) into HTML. Used by the app's Help screen and by help.html.
   Supports headings, paragraphs, lists (one level of nesting), numbered lists, > tips, tables, **bold**, *italic*,
   `code`, [links](Page-Name or https://…) and bare https:// links. opts.page(slug) / opts.ext(url) return link attributes. */
function helpEsc(s){return String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
function helpInline(t,opts){
 const keep=[];const hold=h=>{keep.push(h);return '\u0000'+(keep.length-1)+'\u0000'};
 t=t.replace(/`([^`]+)`/g,(m,c)=>hold('<code>'+helpEsc(c)+'</code>'));
 t=t.replace(/\[([^\]]+)\]\(([^)\s]+)\)/g,(m,txt,href)=>{const ext=/^(https?:|mailto:)/i.test(href);
  return hold(`<a ${ext?opts.ext(href):opts.page(href.replace(/^#/,''))}>${helpEmph(helpEsc(txt))}</a>`)});
 t=t.replace(/https?:\/\/[^\s<>()*]+[^\s<>()*.,;:!?]/g,u=>hold(`<a ${opts.ext(u)}>${helpEsc(u)}</a>`));
 t=helpEmph(helpEsc(t));
 return t.replace(/\u0000(\d+)\u0000/g,(m,i)=>keep[+i])}
function helpEmph(t){return t.replace(/\*\*(.+?)\*\*/g,'<b>$1</b>').replace(/(^|[^*\w])\*([^*\s][^*]*?)\*(?!\w)/g,'$1<i>$2</i>')}
function helpRender(md,opts){
 const L=String(md).replace(/\r/g,'').split('\n');let i=0,h='';
 const isTable=k=>/^\s*\|.*\|\s*$/.test(L[k]||'')&&/^\s*\|[\s:|-]+\|\s*$/.test(L[k+1]||'');
 const cells=s=>s.trim().replace(/^\||\|$/g,'').split('|').map(c=>c.trim());
 const listItem=s=>s.match(/^(\s*)([-*]|\d+\.)\s+(.*)$/);
 while(i<L.length){const line=L[i];
  if(!line.trim()){i++;continue}
  let m;
  if((m=line.match(/^(#{1,4})\s+(.*)$/))){const n=m[1].length;h+=`<h${n+1} class="h${n}">${helpInline(m[2],opts)}</h${n+1}>`;i++;continue}
  if(/^>\s?/.test(line)){let q=[];while(i<L.length&&/^>\s?/.test(L[i])){q.push(L[i].replace(/^>\s?/,''));i++}h+=`<div class="tip">${helpRender(q.join('\n'),opts)}</div>`;continue}
  if(isTable(i)){const head=cells(L[i]);i+=2;let rows='';while(i<L.length&&/^\s*\|/.test(L[i])){rows+='<tr>'+cells(L[i]).map(c=>`<td>${helpInline(c,opts)}</td>`).join('')+'</tr>';i++}
   h+=`<div class="tblw"><table><thead><tr>${head.map(c=>`<th>${helpInline(c,opts)}</th>`).join('')}</tr></thead><tbody>${rows}</tbody></table></div>`;continue}
  if((m=listItem(line))&&m[1].length<2){const ordered=/\d/.test(m[2]);let items=[];
   while(i<L.length){const x=listItem(L[i]);if(x&&x[1].length<2&&(/\d/.test(x[2])===ordered)){items.push({t:x[3],sub:[]});i++}
    else if(x&&x[1].length>=2&&items.length){items[items.length-1].sub.push(x);i++}
    else if(L[i].trim()&&/^\s{2,}\S/.test(L[i])&&items.length){items[items.length-1].t+=' '+L[i].trim();i++}
    else break}
   const tag=ordered?'ol':'ul';
   h+=`<${tag}>${items.map(it=>`<li>${helpInline(it.t,opts)}${it.sub.length?`<${/\d/.test(it.sub[0][2])?'ol':'ul'}>${it.sub.map(s=>`<li>${helpInline(s[3],opts)}</li>`).join('')}</${/\d/.test(it.sub[0][2])?'ol':'ul'}>`:''}</li>`).join('')}</${tag}>`;continue}
  let p=[];while(i<L.length&&L[i].trim()&&!/^(#{1,4}\s|>|\s*([-*]|\d+\.)\s)/.test(L[i])&&!isTable(i)){p.push(L[i].trim());i++}
  if(!p.length){p.push(line.trim());i++}
  h+=`<p>${helpInline(p.join(' '),opts)}</p>`}
 return h}
/* plain text of a page, for reading aloud */
function helpPlain(md){return String(md).replace(/^\s*\|[\s:|-]+\|\s*$/gm,'').replace(/\|/g,' ').replace(/\[([^\]]+)\]\([^)]+\)/g,'$1').replace(/[#>*`]/g,'').replace(/^\s*[-]\s+/gm,'').replace(/\s+/g,' ').trim()}
