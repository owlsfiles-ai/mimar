'use strict';
/* Mi'mar Desktop — pure 2D geometry for editing operations.
   GPL-3.0-or-later. Original implementation; works in Electron
   renderer and Node (unit tests).

   OFFSET: parallel copy of a line/polyline primitive at a given
   distance toward a picked side point (the AutoCAD/LibreCAD
   workflow). Primitives here are tessellated (circles/arcs arrive
   as dense polylines), so offsetting segment-by-segment with miter
   joins reproduces the true offset curve to tessellation accuracy.

   Honest limits (reported as error codes, never silent corruption):
   - 'unsupported'  text/fill/hatch/mask/point primitives
   - 'distance'     non-positive or non-finite distance
   - 'side'         side point on the (open) polyline itself
   - 'degenerate'   fewer than 2 distinct vertices
   - 'collapse'     distance so large a segment reverses / the
                    closed loop inverts (e.g. inward past centre)
   - 'self-intersect' result would cross itself (narrow concave
                    notch); AutoCAD trims such loops, we refuse
                    rather than emit corrupt geometry. Checked for
                    results up to 800 vertices. */

function cleanVertices(pts, closed) {
  const vs = [];
  for (let i = 0; i + 1 < pts.length; i += 3) {
    const v = [pts[i], pts[i + 1], pts[i + 2] || 0];
    const last = vs[vs.length - 1];
    if (!last || Math.hypot(v[0] - last[0], v[1] - last[1]) > 1e-10) vs.push(v);
  }
  if (closed && vs.length > 1) {
    const a = vs[0], b = vs[vs.length - 1];
    if (Math.hypot(a[0] - b[0], a[1] - b[1]) <= 1e-10) vs.pop();
  }
  return vs;
}
function signedArea(vs) {
  let s = 0;
  for (let i = 0; i < vs.length; i++) {
    const j = (i + 1) % vs.length;
    s += vs[i][0] * vs[j][1] - vs[j][0] * vs[i][1];
  }
  return s / 2;
}
function pointInPolygon(vs, x, y) {
  let inside = false;
  for (let i = 0, j = vs.length - 1; i < vs.length; j = i++) {
    const [xi, yi] = vs[i], [xj, yj] = vs[j];
    if ((yi > y) !== (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside;
  }
  return inside;
}
function segmentsCross(a, b, c, d) {
  const o = (p, q, r) => (q[0] - p[0]) * (r[1] - p[1]) - (q[1] - p[1]) * (r[0] - p[0]);
  const o1 = o(a, b, c), o2 = o(a, b, d), o3 = o(c, d, a), o4 = o(c, d, b);
  return ((o1 > 0) !== (o2 > 0)) && ((o3 > 0) !== (o4 > 0)) &&
         Math.abs(o1) > 1e-12 && Math.abs(o2) > 1e-12 &&
         Math.abs(o3) > 1e-12 && Math.abs(o4) > 1e-12;
}
function selfIntersects(vs, closed) {
  const n = vs.length, m = closed ? n : n - 1;
  if (m > 800) return false; // documented cap; collapse check still applies
  for (let i = 0; i < m; i++) {
    const a = vs[i], b = vs[(i + 1) % n];
    for (let j = i + 2; j < m; j++) {
      if (closed && i === 0 && j === m - 1) continue; // wrap neighbours
      if (segmentsCross(a, b, vs[j], vs[(j + 1) % n])) return true;
    }
  }
  return false;
}

/* prim: {kind, pts:[x,y,z,...], closed}; side: [x,y] picked point.
   Returns {pts:[x,y,z,...], closed} or {error:code}. */
function offsetPrim(prim, distance, side) {
  if (!prim || prim.kind !== 'line' || !prim.pts) return { error: 'unsupported' };
  if (!Number.isFinite(distance) || distance <= 0) return { error: 'distance' };
  if (!side || !Number.isFinite(side[0]) || !Number.isFinite(side[1])) return { error: 'side' };
  const closed = !!prim.closed;
  const vs = cleanVertices(prim.pts, closed);
  if (vs.length < 2 || (closed && vs.length < 3)) return { error: 'degenerate' };
  const n = vs.length, m = closed ? n : n - 1; // segment count

  // unit direction + left normal per segment
  const dir = [], nrm = [];
  for (let i = 0; i < m; i++) {
    const a = vs[i], b = vs[(i + 1) % n];
    const dx = b[0] - a[0], dy = b[1] - a[1], len = Math.hypot(dx, dy);
    if (len <= 1e-12) return { error: 'degenerate' };
    dir.push([dx / len, dy / len]);
    nrm.push([-dy / len, dx / len]); // left of travel
  }

  // side sign: +1 = offset to the left of travel, -1 = right
  let sign;
  if (closed) {
    const area = signedArea(vs);
    if (Math.abs(area) <= 1e-12) return { error: 'degenerate' };
    // CCW (area>0): interior is left. Inside pick => inward.
    const inside = pointInPolygon(vs, side[0], side[1]);
    sign = (inside === (area > 0)) ? 1 : -1;
  } else {
    // nearest segment decides; a pick on the line has no side
    let bd = Infinity, cross = 0;
    for (let i = 0; i < m; i++) {
      const a = vs[i], b = vs[(i + 1) % n];
      const dx = b[0] - a[0], dy = b[1] - a[1], l2 = dx * dx + dy * dy;
      let s = l2 ? ((side[0] - a[0]) * dx + (side[1] - a[1]) * dy) / l2 : 0;
      s = Math.max(0, Math.min(1, s));
      const d = Math.hypot(side[0] - (a[0] + s * dx), side[1] - (a[1] + s * dy));
      if (d < bd) { bd = d; cross = dir[i][0] * (side[1] - a[1]) - dir[i][1] * (side[0] - a[0]); }
    }
    if (Math.abs(cross) <= 1e-12) return { error: 'side' };
    sign = cross > 0 ? 1 : -1;
  }
  const d = sign * distance;

  // offset line per segment: point + direction
  const offPt = i => [vs[i][0] + d * nrm[i][0], vs[i][1] + d * nrm[i][1]];

  // join at each vertex: [point] miter, or [prevEnd, nextStart] bevel
  const MITER_LIMIT = 4; // x distance, as in professional CAD
  const joins = new Array(n);
  const joinAt = (vi, prevSeg, nextSeg) => {
    const v = vs[vi];
    const p1 = offPt(prevSeg), d1 = dir[prevSeg];
    const p2 = offPt(nextSeg), d2 = dir[nextSeg];
    const denom = d1[0] * d2[1] - d1[1] * d2[0];
    if (Math.abs(denom) > 1e-12) {
      const t = ((p2[0] - p1[0]) * d2[1] - (p2[1] - p1[1]) * d2[0]) / denom;
      const ix = p1[0] + t * d1[0], iy = p1[1] + t * d1[1];
      if (Math.hypot(ix - v[0], iy - v[1]) <= MITER_LIMIT * distance)
        return [[ix, iy, v[2]]];
    }
    // bevel (sharp corner or parallel/reversing segments)
    return [
      [v[0] + d * nrm[prevSeg][0], v[1] + d * nrm[prevSeg][1], v[2]],
      [v[0] + d * nrm[nextSeg][0], v[1] + d * nrm[nextSeg][1], v[2]],
    ];
  };
  if (closed) {
    for (let i = 0; i < n; i++) joins[i] = joinAt(i, (i - 1 + m) % m, i);
  } else {
    joins[0] = [[vs[0][0] + d * nrm[0][0], vs[0][1] + d * nrm[0][1], vs[0][2]]];
    for (let i = 1; i < n - 1; i++) joins[i] = joinAt(i, i - 1, i);
    joins[n - 1] = [[vs[n - 1][0] + d * nrm[m - 1][0], vs[n - 1][1] + d * nrm[m - 1][1], vs[n - 1][2]]];
  }

  // collapse: any offset segment reversing against its source segment
  for (let i = 0; i < m; i++) {
    const startJoin = joins[i], endJoin = joins[(i + 1) % n];
    const a = startJoin[startJoin.length - 1], b = endJoin[0];
    const dot = (b[0] - a[0]) * dir[i][0] + (b[1] - a[1]) * dir[i][1];
    if (dot <= 1e-12) return { error: 'collapse' };
  }

  const out = [];
  for (let i = 0; i < n; i++) for (const p of joins[i]) {
    const last = out[out.length - 1];
    if (!last || Math.hypot(p[0] - last[0], p[1] - last[1]) > 1e-10) out.push(p);
  }
  if (closed && out.length > 1) {
    const a = out[0], b = out[out.length - 1];
    if (Math.hypot(a[0] - b[0], a[1] - b[1]) <= 1e-10) out.pop();
  }
  if (out.length < 2 || (closed && out.length < 3)) return { error: 'collapse' };
  if (closed) {
    const a0 = signedArea(vs), a1 = signedArea(out);
    if (Math.abs(a1) <= 1e-12 || (a1 > 0) !== (a0 > 0)) return { error: 'collapse' };
  }
  if (selfIntersects(out, closed)) return { error: 'self-intersect' };

  const pts = [];
  for (const p of out) pts.push(p[0], p[1], p[2]);
  return { pts, closed };
}

const geomApi = { offsetPrim };
if (typeof module !== 'undefined' && module.exports) module.exports = geomApi;
if (typeof window !== 'undefined') window.MimarGeom = geomApi;
