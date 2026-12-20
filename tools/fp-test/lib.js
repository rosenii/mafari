const vm = require('vm'), fs = require('fs');
const src = fs.readFileSync(process.argv[2] || '../fp_new.js', 'utf8')
  .replace('/*@MAFARI_FP_CFG@*/null', JSON.stringify({mask:15, seed:12345, rules:['https://a.com'], embedders:[]}));

const STUB = `
class ImageData { constructor(w,h){ this._w=w; this._h=h; this._d=new Uint8ClampedArray(w*h*4);} get data(){return this._d} get width(){return this._w} get height(){return this._h} }
class TextMetrics { constructor(w){ this._w=w } get width(){ return this._w } get actualBoundingBoxLeft(){ return 1 } }
class CanvasRenderingContext2D {
  constructor(c){ this._c=c; this._px=new Uint8ClampedArray(c._w*c._h*4).fill(100); }
  get canvas(){ return this._c }
  get font(){ return '10px x' }
  getImageData(x,y,w,h){ const i=new ImageData(w,h); i._d.set(this._px.subarray(0,w*h*4)); return i; }
  putImageData(img,x,y){ const o=(y*this._c._w+x)*4; for(let k=0;k<4;k++) this._px[o+k]=img.data[k]; }
  drawImage(src){ if(src._ctx) this._px.set(src._ctx._px.subarray(0,this._px.length)); }
  measureText(t){ return new TextMetrics(String(t).length*5); }
}
class HTMLCanvasElement {
  constructor(){ this._w=300; this._h=150 }
  get width(){ return this._w } set width(v){ this._w=v; if(this._ctx) this._ctx._px=new Uint8ClampedArray(this._w*this._h*4).fill(100) }
  get height(){ return this._h } set height(v){ this._h=v; if(this._ctx) this._ctx._px=new Uint8ClampedArray(this._w*this._h*4).fill(100) }
  getContext(t){ if(!this._ctx) this._ctx=new CanvasRenderingContext2D(this); return this._ctx }
  toDataURL(){ return 'data:' + Array.from(this._ctx._px.subarray(0,20*20*4)).join(',') }
  toBlob(cb){ cb(this.toDataURL()) }
}
class AudioBuffer { constructor(){ this._c=new Float32Array(5000).map((_,i)=>Math.sin(i/7)) } getChannelData(c){ return this._c } copyFromChannel(d,c,o){ for(let i=0;i<d.length;i++) d[i]=this._c[i+(o||0)] } }
class OfflineAudioContext extends EventTarget {
  startRendering(){ const b=new AudioBuffer(); return new Promise(r=>setTimeout(()=>{ r(b); const e=new Event('complete'); e.renderedBuffer=b; this.dispatchEvent(e); },1)); }
}
class FontFace { constructor(f,s){ this.f=f } load(){ return Promise.resolve(this) } }
class Element { get tagName(){ return this._tag||'DIV' } }
class HTMLIFrameElement extends Element { constructor(){ super(); this._tag='IFRAME' } get contentWindow(){ return this._w } get contentDocument(){ return this._w && this._w.document } }
class Document { createElement(t){ return t==='canvas'? new HTMLCanvasElement() : new Element() } }
const document = new Document(); document.defaultView = globalThis; document.addEventListener=()=>{}; document.visibilityState='visible';
globalThis.document=document;
Object.assign(globalThis,{ImageData,TextMetrics,CanvasRenderingContext2D,HTMLCanvasElement,AudioBuffer,OfflineAudioContext,FontFace,Element,HTMLIFrameElement,Document,
  AnalyserNode:class{ getFloatFrequencyData(a){} }, Navigator:class{}, window:globalThis, self:globalThis, top:globalThis, location:{ancestorOrigins:[]},
  open(){ return globalThis.__popup }, console:{log(){}}});
`;
function realm(origin){
  const ctx = vm.createContext({EventTarget, Event, Promise, setTimeout, DOMException, console});
  vm.runInContext(STUB + `globalThis.origin=${JSON.stringify(origin)};`, ctx);
  return ctx;
}

module.exports={vm,src,realm};
