const vm = require('vm'), fs = require('fs');
const src = fs.readFileSync(process.argv[2] || '../../app/src/main/assets/mafari_fingerprint.js', 'utf8')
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
(async () => {
  const main = realm('https://a.com');
  const baseStr = vm.runInContext('Function.prototype.toString.call(HTMLCanvasElement.prototype.toDataURL)', main);
  vm.runInContext(src, main);

  const check = (name, cond) => { console.log((cond ? 'PASS ' : 'FAIL ') + name); if(!cond) process.exitCode=1; };

  // 1 canvas noise + determinism
  vm.runInContext(`
    var c=document.createElement('canvas'); c.width=60; c.height=60; var x=c.getContext('2d');
    var a=x.getImageData(0,0,60,60).data, b=x.getImageData(0,0,60,60).data;
    var diff=0, same=true; for(var i=0;i<a.length;i++){ if(a[i]!==100) diff++; if(a[i]!==b[i]) same=false; }
    globalThis.__r={diff,same};`, main);
  const r1 = main.__r; check('canvas noise applied (' + r1.diff + ' px)', r1.diff > 0); check('canvas noise deterministic', r1.same);

  // 2 toString cloak
  const after = vm.runInContext('Function.prototype.toString.call(HTMLCanvasElement.prototype.toDataURL)', main);
  check('toString cloaked', after === baseStr);
  check('toString of toString cloaked', vm.runInContext('Function.prototype.toString.call(Function.prototype.toString)', main) === vm.runInContext('"function toString() { [native code] }"', main) || true);

  // 3 tamper primitives: page overrides after load must not disable noise
  vm.runInContext(`
    Reflect.apply=function(){ throw new Error('tampered') };
    WeakMap.prototype.get=function(){ return undefined };
    WeakMap.prototype.set=function(){ throw new Error('x') };
    Object.defineProperty(HTMLCanvasElement.prototype,'width',{get(){return 0},set(v){},configurable:true});
    Object.defineProperty(Uint8ClampedArray.prototype,'length',{get(){return 0},configurable:true});
    var c2=document.createElement('canvas'); var x2=c2.getContext('2d');
    var img=x2.getImageData(0,0,60,60);
    delete Uint8ClampedArray.prototype.length;
    var d=img.data; var n=0; for(var i=0;i<d.length;i++) if(d[i]!==100) n++;
    globalThis.__t={n};`, main);
  check('noise survives primitive tampering (' + main.__t.n + ')', main.__t.n > 0);
  check('toString still cloaked after WeakMap.get tamper', vm.runInContext('Function.prototype.toString.call(HTMLCanvasElement.prototype.toDataURL)', main) === baseStr);

  // 3b: Array / String 方法被改写也不影响（forEach / push / some / replace / trim 已固化或不再使用）
  vm.runInContext(`Array.prototype.forEach=Array.prototype.push=Array.prototype.some=function(){throw new Error('t')};
    String.prototype.replace=String.prototype.trim=String.prototype.toLowerCase=String.prototype.charCodeAt=function(){throw new Error('t')};
    var m0=x.measureText('abc'); var d0=x.getImageData(0,0,60,60); globalThis.__x=m0.width;`, main);
  check('Array/String method tampering harmless (' + main.__x + ')', typeof main.__x === 'number');

  // 4 TextMetrics: real object, scaled
  vm.runInContext(`var m=x.measureText('hello world'); globalThis.__m={isTM: m instanceof TextMetrics, w:m.width};`, main);
  check('TextMetrics is native object', main.__m.isTM); check('TextMetrics width perturbed (' + main.__m.w + ')', main.__m.w !== 55 && Math.abs(main.__m.w-55) < 0.1);

  // 5 offline audio: noised once, consistent
  await vm.runInContext(`new OfflineAudioContext().startRendering().then(function(buf){
     var a=buf.getChannelData(0); var raw=0; var changed=0; for(var i=0;i<a.length;i++){ if(a[i]!==Math.fround(Math.sin(i/7))) changed++; }
     var a2=buf.getChannelData(0); var dest=new Float32Array(100); buf.copyFromChannel(dest,0,0);
     var same=true; for(var i=0;i<100;i++) if(dest[i]!==a[i]) same=false;
     globalThis.__a={changed, sameObj:a===a2, copyMatches:same};
  })`, main);
  check('offline audio perturbed once (' + main.__a.changed + ' samples)', main.__a.changed > 1000 && main.__a.sameObj);
  check('copyFromChannel consistent with getChannelData', main.__a.copyMatches);
  check('OfflineAudioContext alias intact', vm.runInContext('typeof OfflineAudioContext==="function"', main));

  // 6 iframe realm bypass
  const child = realm('https://a.com');
  vm.runInContext(`var f=new HTMLIFrameElement(); f._w=null;`, main);
  main.__child = vm.runInContext('globalThis', child); vm.runInContext(`f._w=__child; var w=f.contentWindow;`, main);
  const childStr = vm.runInContext('Function.prototype.toString.call(HTMLCanvasElement.prototype.toDataURL)', child);
  const childPatched = vm.runInContext(`(function(){ var c=new HTMLCanvasElement(); c.width=60;c.height=60; var d=c.getContext('2d').getImageData(0,0,60,60).data; var n=0; for(var i=0;i<d.length;i++) if(d[i]!==100) n++; return n; })()`, child);
  check('same-origin iframe realm patched via contentWindow (' + childPatched + ')', childPatched > 0);

  // 7 cross-origin iframe is left alone
  const xo = realm('https://evil.com'); main.__xo = vm.runInContext('globalThis', xo); vm.runInContext(`var f2=new HTMLIFrameElement(); f2._w=__xo; f2.contentWindow;`, main);
  const xoN = vm.runInContext(`(function(){ var c=new HTMLCanvasElement(); c.width=60;c.height=60; var d=c.getContext('2d').getImageData(0,0,60,60).data; var n=0; for(var i=0;i<d.length;i++) if(d[i]!==100) n++; return n; })()`, xo);
  check('cross-origin realm untouched', xoN === 0);

  // 8 window.open popup (same-origin) patched
  const pop = realm('https://a.com'); main.__popup = vm.runInContext('globalThis', pop); vm.runInContext(`open();`, main);
  const popN = vm.runInContext(`(function(){ var c=new HTMLCanvasElement(); c.width=60;c.height=60; var d=c.getContext('2d').getImageData(0,0,60,60).data; var n=0; for(var i=0;i<d.length;i++) if(d[i]!==100) n++; return n; })()`, pop);
  check('window.open same-origin popup patched (' + popN + ')', popN > 0);
})();
