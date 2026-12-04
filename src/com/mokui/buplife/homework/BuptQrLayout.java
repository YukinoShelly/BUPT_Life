package com.mokui.buplife.homework;

/** Fits the school's live login iframe within the phone's viewport. */
final class BuptQrLayout {
    private BuptQrLayout() {
    }

    static String script(boolean focus) {
        return "(function(focus){"
                + "const origin='https://auth.bupt.edu.cn', form='/authserver/cas/login-normal.html';"
                + "if(location.origin!==origin || location.pathname!=='/authserver/login')return 'unavailable';"
                + "const frame=document.getElementById('loginIframe');"
                + "if(!frame || !frame.getAttribute('src'))return 'unavailable';"
                + "let source;try{source=new URL(frame.getAttribute('src'),location.href);}"
                + "catch(error){return 'unavailable';}"
                + "if(source.origin!==origin || source.pathname!==form)return 'unavailable';"
                + "const viewport=document.documentElement;"
                + "const width=Math.min(window.innerWidth,viewport.clientWidth||window.innerWidth);"
                + "const height=Math.min(window.innerHeight,viewport.clientHeight||window.innerHeight);"
                + "if(width<100 || height<100)return 'unavailable';"
                + "const desktopWidth=Math.max(width,1280), desktopHeight=Math.max(height,800);"
                + "function set(name,value){if(frame.style.getPropertyValue(name)!==value"
                + "|| frame.style.getPropertyPriority(name)!=='important')frame.style.setProperty(name,value,'important');}"
                + "set('position','fixed');set('top','0px');set('left','0px');set('right','auto');set('bottom','auto');"
                + "set('width',desktopWidth+'px');set('height',desktopHeight+'px');set('border-width','0px');"
                + "set('margin','0px');set('max-width','none');set('max-height','none');set('transform-origin','0px 0px');"
                + "let box=focus?findCode():null;"
                + "const focused=!!box;"
                + "if(!box)box={left:0,top:0,width:desktopWidth,height:desktopHeight};"
                + "const margin=focused?16:0;"
                + "const scale=Math.min((width-2*margin)/box.width,(height-2*margin)/box.height,focused?1.65:1);"
                + "const x=(width-box.width*scale)/2-box.left*scale;"
                + "const y=(height-box.height*scale)/2-box.top*scale;"
                + "set('transform','translate('+x+'px, '+y+'px) scale('+scale+')');"
                + "return focused?'focused':'full-page';"
                + "function findCode(){"
                + "const doc=frame.contentDocument; if(!doc || !doc.body)return null;"
                + "let page;try{page=new URL(frame.contentWindow.location.href);}catch(error){return null;}"
                + "if(page.origin!==origin || page.pathname!==form)return null;"
                + "let best=null,bestScore=0;"
                + "for(const element of doc.querySelectorAll('img,canvas,svg,iframe')){"
                + "const r=element.getBoundingClientRect(), visibility=doc.defaultView.getComputedStyle(element);"
                + "if(!element.getClientRects().length || visibility.visibility!=='visible' || visibility.opacity==='0'"
                + "|| r.width<90 || r.height<90 || r.width/r.height<0.72 || r.width/r.height>1.38"
                + "|| (element.tagName==='IMG' && (!element.complete || element.naturalWidth===0)))continue;"
                + "let score=0,node=element;"
                + "for(let depth=0;node && node!==doc.body && depth<4;node=node.parentElement,depth++){"
                + "const hint=['id','class','alt','title','aria-label'].map(k=>node.getAttribute(k)||'').join(' ');"
                + "if(/qr[\\s_-]*(?:code|img|image|box|pic)|\\bqr\\b|二维码/i.test(hint))score=Math.max(score,6-depth);"
                + "const wording=(node.textContent||'').trim();"
                + "if(wording.length<250 && /请.{0,18}扫描二维码.{0,12}登录/.test(wording))score=Math.max(score,3);"
                + "}"
                + "if(score>bestScore && r.left>=0 && r.top>=0 && r.right<=desktopWidth && r.bottom<=desktopHeight){"
                + "bestScore=score;best={left:r.left-12,top:r.top-12,width:r.width+24,height:r.height+24};}"
                + "}return best;}"
                + "})(" + focus + ")";
    }
}
