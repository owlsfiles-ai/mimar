'use strict';
/* Mi'mar numerals: western 1234567890 by default (Hamza, 2026-12-27);
   eastern ١٢٣٤٥٦٧٨٩٠ only when chosen in settings. Display layer only:
   file formats, commands and stored values always stay western. */
(function(g){
  const E='٠١٢٣٤٥٦٧٨٩';
  function convert(s,eastern){
    s=String(s);
    return eastern ? s.replace(/[0-9]/g,d=>E[+d])
                   : s.replace(/[٠-٩۰-۹]/g,d=>String(d.charCodeAt(0)%16));
  }
  function resolve(saved){ return saved==='eastern'?'eastern':'western'; }
  const api={convert,resolve};
  if(typeof module!=='undefined'&&module.exports)module.exports=api;
  g.MimarNumerals=api;
})(typeof window!=='undefined'?window:globalThis);
