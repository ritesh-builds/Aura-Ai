export type Theme = "dune" | "pulse" | "ink";

export function AuraMark({ busy }: { busy: boolean }) {
  return (
    <svg className="auraMark" data-busy={busy || undefined} width="36" height="32" viewBox="0 0 40 32" aria-hidden>
      <path className="auraBar1" fill="currentColor" d="M0 30 16 2h8L8 30z"/>
      <path className="auraBar2" fill="currentColor" d="M13 30L25 9l14 21h-9l-5-8-4 8Z"/>
    </svg>
  );
}

export function Mark({ model }: { model: string }) {
  if (model.startsWith("gemma")) return (
    <svg className="mark" viewBox="0 0 40 40" aria-hidden>
      <path d="M20 1 39 20 20 39 1 20Z" fill="#3285ef"/>
      <path d="M1 20 20 1v19L12 31Z" fill="#73d3ff"/>
      <path d="M12 31 20 20l19 0-19 19Z" fill="#175acb"/>
      <path d="M12 20 20 12 28 20 20 28Z" fill="#fff"/>
    </svg>
  );
  return (
    <svg className="mark" viewBox="0 0 40 40" aria-hidden>
      {[0,120,240].map(a => <path key={a} transform={`rotate(${a} 20 20)`} fill="#7860f9"
        d="M18 1h5l5.3 9.3h6.4l-7 12.1-2.6-4.5 2-3.5h-1.5L20.5 5.6 15 15l-5.1.1Z"/>)}
      <path fill="#7860f9" d="M20 14.3 25 23H15Z"/>
    </svg>
  );
}

// Each ridge is drawn as a series of fine topographic contours.
function Landscape() {
  const ridges = [
    ["M0 282 Q344 248 534 188 T811 137 Q900 159 1020 85 T1280 54", "#f29965"],
    ["M0 304 Q230 278 405 225 T753 200 C904 225 955 113 1128 140 S1235 125 1280 128", "#ed7347"],
    ["M0 364 C196 257 347 338 521 253 S772 124 927 210 S1159 186 1280 213", "#cd4b2c"],
    ["M0 394 Q233 293 470 310 C645 322 684 249 812 242 S1035 201 1114 180 S1205 161 1280 177", "#8e3329"],
    ["M0 400 Q230 426 568 311 T943 289 C1122 344 1153 236 1280 211", "#451f20"],
  ];
  return <>
    <defs>
      <linearGradient id="sky" x2="0.88" y2="0.45">
        <stop stopColor="#ffeacb"/><stop offset=".63" stopColor="#ffb174"/><stop offset="1" stopColor="#ff693f"/>
      </linearGradient>
      <linearGradient id="haze">
        <stop stopColor="#fff0d9"/><stop offset=".22" stopColor="#ffead0" stopOpacity=".94"/>
        <stop offset=".58" stopColor="#ffe7be" stopOpacity="0"/>
      </linearGradient>
      <filter id="grain"><feTurbulence type="fractalNoise" baseFrequency=".58" numOctaves="3" stitchTiles="stitch"/></filter>
    </defs>
    <path fill="url(#sky)" d="M0 0H1280V340H0Z"/>
    <circle fill="#fff2c7" cx="935" cy="138" r="98"/>
    {ridges.map(([d, color]) => <g key={color}>
      <path fill={color} d={d+" V500H0Z"}/>
      {Array.from({length: 42}, (_, i) => <path key={i} d={d}
        transform={`translate(0 ${i * 3.5}) skewX(${-i * .1})`}
        fill="none" stroke="#ffdfa5" strokeWidth=".95" opacity=".39"/>)}
    </g>)}
    <path fill="url(#haze)" d="M0 0H1280V340H0Z"/>
    <path filter="url(#grain)" opacity=".21" style={{mixBlendMode:"multiply"}} d="M0 0H1280V340H0Z"/>
  </>;
}

function Wave() {
  return <>
    <defs>
      <linearGradient id="pulse">
        <stop stopColor="#775aff" stopOpacity="0"/><stop offset=".35" stopColor="#966aff"/>
        <stop offset=".6" stopColor="#debbff"/><stop offset=".82" stopColor="#45dffa"/><stop offset="1" stopColor="#2972ff"/>
      </linearGradient>
    </defs>
    {Array.from({length: 88}, (_, i) => {
      const t = i / 87;
      return <path key={i} stroke="url(#pulse)" strokeWidth="1.12" fill="none" opacity=".8"
        d={`M360 200 C540 ${50+300*t} 605 ${330-280*t} 770 ${166+45*Math.sin(t*5)} S930 ${-150+650*t} 1080 ${165-70*Math.sin(t*4)} S1230 ${405-465*t} 1330 202`}/>;
    })}
  </>;
}

function Ink() {
  return <g fill="none" stroke="currentColor" strokeWidth="1.2">
    {Array.from({length: 68}, (_, i) => <ellipse key={i} cx="968" cy="170" rx="256" ry="95"
      transform={`rotate(${-40 + i * 1.3} 968 170) translate(${22*Math.sin(i / 12)} 0)`}/>)}
  </g>;
}

export function Artwork({ theme }: { theme: Theme }) {
  return <svg className="art" aria-hidden viewBox="0 0 1280 340" preserveAspectRatio="none">
    {theme === "dune" ? <Landscape/> : theme === "pulse" ? <Wave/> : <Ink/>}
  </svg>;
}
