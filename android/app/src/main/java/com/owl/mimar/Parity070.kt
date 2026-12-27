// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import kotlin.math.*

/** حزمة مضاهاة 0.7: منطق نقي أصلي قابل للاختبار (تحرير/قيود/3D/طباعة). */

// ---------- قيود رسم: Ortho/Polar/مسافة ----------
fun constrainOrtho(anchor: Pt, p: Pt): Pt =
    if (abs(p.x-anchor.x) >= abs(p.y-anchor.y)) Pt(p.x, anchor.y) else Pt(anchor.x, p.y)
fun constrainPolar(anchor: Pt, p: Pt, stepDeg: Double = 15.0): Pt {
    if (stepDeg <= 0) return p
    val dx=p.x-anchor.x; val dy=p.y-anchor.y; val len=hypot(dx,dy); if(len==0.0) return p
    val snapped=Math.round(Math.toDegrees(atan2(dy,dx))/stepDeg)*stepDeg
    val r=Math.toRadians(snapped); return Pt(anchor.x+len*cos(r), anchor.y+len*sin(r))
}
fun constrainDistance(anchor: Pt, p: Pt, distance: Double): Pt {
    val dx=p.x-anchor.x; val dy=p.y-anchor.y; val len=hypot(dx,dy)
    if(len==0.0||distance<=0) return p
    return Pt(anchor.x+dx/len*distance, anchor.y+dy/len*distance)
}

// ---------- مقابض وتحرير علامات ----------
fun overlayGrips(o: Overlay): List<Pt> = when(o.kind) {
    "circle" -> if(o.pts.size>=2) listOf(o.pts[0],o.pts[1],
        Pt(o.pts[0].x-(o.pts[1].x-o.pts[0].x),o.pts[0].y),
        Pt(o.pts[0].x,o.pts[0].y+(o.pts[1].x-o.pts[0].x))) else o.pts
    "rect" -> if(o.pts.size>=2) listOf(o.pts[0],Pt(o.pts[1].x,o.pts[0].y),o.pts[1],Pt(o.pts[0].x,o.pts[1].y)) else o.pts
    else -> o.pts
}
fun moveOverlayGrip(o: Overlay, gripIndex: Int, to: Pt): Overlay? {
    if(gripIndex<0) return null
    return when(o.kind) {
        "rect" -> { if(o.pts.size<2||gripIndex>3) null else {
            val a=o.pts[0]; val b=o.pts[1]
            val na=when(gripIndex){0->to;1->Pt(a.x,to.y);2->a;else->Pt(to.x,a.y)}
            val nb=when(gripIndex){0->b;1->Pt(to.x,b.y);2->to;else->Pt(b.x,to.y)}
            o.copy(pts=listOf(na,nb)) } }
        "circle" -> { if(o.pts.size<2) null else when(gripIndex){
            0->{val r=o.pts[0].dist(o.pts[1]);o.copy(pts=listOf(to,Pt(to.x+r,to.y)))}
            1,2,3->o.copy(pts=listOf(o.pts[0],Pt(o.pts[0].x+o.pts[0].dist(to),o.pts[0].y)))
            else->null } }
        else -> if(gripIndex>=o.pts.size) null else
            o.copy(pts=o.pts.mapIndexed{i,p->if(i==gripIndex)to else p})
    }
}

/** تقاطع خطين لا نهائيين، null عند التوازي. */
fun lineIntersection(a:Pt,b:Pt,c:Pt,d:Pt):Pt?{
    val r=Pt(b.x-a.x,b.y-a.y); val s=Pt(d.x-c.x,d.y-c.y)
    val den=r.x*s.y-r.y*s.x; if(abs(den)<1e-12) return null
    val t=((c.x-a.x)*s.y-(c.y-a.y)*s.x)/den
    return Pt(a.x+r.x*t,a.y+r.y*t)
}
/** قص/تمديد علامة خطية حتى خط حدّ (Trim/Extend الحقيقيان بهندسة). */
fun trimExtendToBoundary(o:Overlay,boundaryA:Pt,boundaryB:Pt):Overlay?{
    if(o.pts.size<2) return null
    val hit=lineIntersection(o.pts.first(),o.pts.last(),boundaryA,boundaryB)?:return null
    return o.copy(pts=listOf(o.pts.first(),hit),value=o.pts.first().dist(hit),
        text=fmt(o.pts.first().dist(hit)))
}

/** شطف/تدوير زوايا متعدد خطوط مغلق أو مفتوح (Fillet/Chamfer). */
fun chamferPolyline(pts:List<Pt>,closed:Boolean,dist:Double):List<Pt>{
    if(pts.size<3||dist<=0) return pts
    val out=ArrayList<Pt>(); val n=pts.size
    val idx=if(closed)0 until n else 0 until n
    for(i in idx){
        if(!closed&&(i==0||i==n-1)){out.add(pts[i]);continue}
        val prev=pts[(i-1+n)%n]; val cur=pts[i]; val next=pts[(i+1)%n]
        val d1=min(dist,cur.dist(prev)*0.45); val d2=min(dist,cur.dist(next)*0.45)
        fun toward(to:Pt,d:Double):Pt{val l=cur.dist(to);return if(l==0.0)cur else Pt(cur.x+(to.x-cur.x)/l*d,cur.y+(to.y-cur.y)/l*d)}
        out.add(toward(prev,d1)); out.add(toward(next,d2))
    }
    return out
}
fun filletPolyline(pts:List<Pt>,closed:Boolean,radius:Double,segments:Int=8):List<Pt>{
    if(pts.size<3||radius<=0) return pts
    val out=ArrayList<Pt>(); val n=pts.size
    for(i in 0 until n){
        if(!closed&&(i==0||i==n-1)){out.add(pts[i]);continue}
        val prev=pts[(i-1+n)%n]; val cur=pts[i]; val next=pts[(i+1)%n]
        val d=min(radius,min(cur.dist(prev),cur.dist(next))*0.45)
        fun toward(to:Pt):Pt{val l=cur.dist(to);return if(l==0.0)cur else Pt(cur.x+(to.x-cur.x)/l*d,cur.y+(to.y-cur.y)/l*d)}
        val p1=toward(prev); val p2=toward(next); out.add(p1)
        for(k in 1 until segments){val t=k.toDouble()/segments
            // منحنى تربيعي عبر الزاوية: تقريب قوس مستقر بلا انفجار
            val x=(1-t)*(1-t)*p1.x+2*(1-t)*t*cur.x+t*t*p2.x
            val y=(1-t)*(1-t)*p1.y+2*(1-t)*t*cur.y+t*t*p2.y
            out.add(Pt(x,y))}
        out.add(p2)
    }
    return out
}

/** مصفوفات نسخ: مستطيلة وقطبية (Array). */
fun arrayRect(o:Overlay,cols:Int,rows:Int,dx:Double,dy:Double):List<Overlay>{
    val c=cols.coerceIn(1,100); val r=rows.coerceIn(1,100)
    if(c*r>1000) return emptyList()
    return (0 until r).flatMap{ry->(0 until c).map{cx->moveOverlay(o,cx*dx,ry*dy)}}
}
fun arrayPolar(o:Overlay,center:Pt,count:Int,totalDeg:Double=360.0):List<Overlay>{
    val n=count.coerceIn(1,360); if(n==1) return listOf(o)
    val step=if(abs(totalDeg)>=359.9)360.0/n else totalDeg/(n-1)
    return (0 until n).map{k->
        val r=Math.toRadians(step*k)
        transformOverlay(o){p->val x=p.x-center.x;val y=p.y-center.y
            Pt(center.x+x*cos(r)-y*sin(r),center.y+x*sin(r)+y*cos(r))}}
}

// ---------- طباعة بمقياس ----------
data class PaperSpec(val name:String,val widthMm:Double,val heightMm:Double)
val PAPER_A4=PaperSpec("A4",297.0,210.0)
val PAPER_A3=PaperSpec("A3",420.0,297.0)
val PAPER_A2=PaperSpec("A2",594.0,420.0)
val PAPER_A1=PaperSpec("A1",841.0,594.0)
/** هل يتسع رسم (بوحدة مم بعد التحويل) لورقة بمقياس 1:denominator مع هامش؟ */
fun fitsPaper(bounds:DoubleArray,unitMm:Double,paper:PaperSpec,denominator:Double,marginMm:Double=10.0):Boolean{
    if(denominator<=0||unitMm<=0) return false
    val w=(bounds[2]-bounds[0])*unitMm/denominator
    val h=(bounds[3]-bounds[1])*unitMm/denominator
    return w<=paper.widthMm-2*marginMm && h<=paper.heightMm-2*marginMm
}
fun bestScaleDenominator(bounds:DoubleArray,unitMm:Double,paper:PaperSpec):Int{
    for(s in listOf(1,2,5,10,20,25,50,75,100,125,150,200,250,500,1000,1250,2500,5000))
        if(fitsPaper(bounds,unitMm,paper,s.toDouble())) return s
    return 10000
}
/** نقاط PDF (1/72 بوصة) لأبعاد ورقة مم. */
fun paperPdfPoints(paper: PaperSpec): Pair<Int, Int> {
    return round(paper.widthMm / 25.4 * 72).toInt() to round(paper.heightMm / 25.4 * 72).toInt()
}

// ---------- 3D أساسي: OBJ/STL وإسقاط أيزومتري ----------
data class Pt3(val x:Double,val y:Double,val z:Double)
data class Mesh3D(val vertices:List<Pt3>,val faces:List<List<Int>>,val name:String){
    fun bounds3():DoubleArray{
        if(vertices.isEmpty()) return DoubleArray(6)
        return doubleArrayOf(vertices.minOf{it.x},vertices.minOf{it.y},vertices.minOf{it.z},
            vertices.maxOf{it.x},vertices.maxOf{it.y},vertices.maxOf{it.z})}
    /** حجم موقع بتثليث مروحي؛ قيمة مطلقة للعرض. */
    fun volume():Double{
        var v=0.0
        for(f in faces){ if(f.size<3) continue
            val a=vertices.getOrNull(f[0])?:continue
            for(k in 1 until f.size-1){
                val b=vertices.getOrNull(f[k])?:continue
                val c=vertices.getOrNull(f[k+1])?:continue
                v+=a.x*(b.y*c.z-b.z*c.y)-a.y*(b.x*c.z-b.z*c.x)+a.z*(b.x*c.y-b.y*c.x)}}
        return abs(v)/6.0}
    fun surfaceArea():Double{
        var s=0.0
        for(f in faces){ if(f.size<3) continue
            val a=vertices.getOrNull(f[0])?:continue
            for(k in 1 until f.size-1){
                val b=vertices.getOrNull(f[k])?:continue
                val c=vertices.getOrNull(f[k+1])?:continue
                val ux=b.x-a.x;val uy=b.y-a.y;val uz=b.z-a.z
                val vx=c.x-a.x;val vy=c.y-a.y;val vz=c.z-a.z
                s+=0.5*sqrt((uy*vz-uz*vy).pow(2)+(uz*vx-ux*vz).pow(2)+(ux*vy-uy*vx).pow(2))}}
        return s}
}
fun projectIso(p:Pt3,yawDeg:Double=35.264, pitchDeg:Double=45.0):Pt{
    val yaw=Math.toRadians(yawDeg); val pitch=Math.toRadians(pitchDeg)
    val x1=p.x*cos(pitch)-p.y*sin(pitch)
    val y1=p.x*sin(pitch)+p.y*cos(pitch)
    return Pt(x1, p.z*cos(yaw)-y1*sin(yaw))
}
fun meshToDrawing(mesh:Mesh3D,yawDeg:Double=35.264,pitchDeg:Double=45.0):Drawing{
    val ents=ArrayList<Ent>()
    val maxFaces=200_000
    for(f in mesh.faces.take(maxFaces)){
        val pts=f.mapNotNull{mesh.vertices.getOrNull(it)}.map{projectIso(it,yawDeg,pitchDeg)}
        if(pts.size>=3) ents.add(PolyE(pts,true,"3D",7))
        else if(pts.size==2) ents.add(LineE(pts[0],pts[1],"3D",7))
    }
    val b=mesh.bounds3()
    ents.add(TextE(Pt(0.0,0.0),"3D ${mesh.faces.size} faces V=${fmt(mesh.volume())} A=${fmt(mesh.surfaceArea())}",
        max(0.01,(b[3]-b[0])*0.02),0.0,"3D-TEXT",3))
    return Drawing(ents,mapOf("3D" to true,"3D-TEXT" to true),
        if(mesh.faces.size>maxFaces) mapOf("LIMIT_3D_FACES" to mesh.faces.size-maxFaces) else emptyMap(),
        mesh.name,"")
}
fun parseObj(text:String,name:String):Mesh3D{
    val verts=ArrayList<Pt3>(); val faces=ArrayList<List<Int>>()
    for(raw in text.lineSequence()){
        val line=raw.trim(); if(line.isEmpty()||line.startsWith("#")) continue
        val parts=line.split(Regex("\\s+"))
        when(parts[0]){
            "v"->if(parts.size>=4){val x=parts[1].toDoubleOrNull();val y=parts[2].toDoubleOrNull();val z=parts[3].toDoubleOrNull()
                if(x!=null&&y!=null&&z!=null&&x.isFinite()&&y.isFinite()&&z.isFinite()) verts.add(Pt3(x,y,z))}
            "f"->if(parts.size>=4){
                val idx=parts.drop(1).mapNotNull{tok->
                    val n=tok.substringBefore('/').toIntOrNull()?:return@mapNotNull null
                    if(n>0)n-1 else verts.size+n}
                if(idx.size>=3) faces.add(idx)}
        }
        if(verts.size>2_000_000||faces.size>2_000_000) break
    }
    if(verts.isEmpty()||faces.isEmpty()) throw IllegalArgumentException("OBJ_EMPTY")
    return Mesh3D(verts,faces,name)
}
fun parseStlAscii(text:String,name:String):Mesh3D{
    val verts=ArrayList<Pt3>(); val faces=ArrayList<List<Int>>(); val cur=ArrayList<Int>()
    for(raw in text.lineSequence()){
        val p=raw.trim().split(Regex("\\s+"))
        if(p.size>=4&&p[0]=="vertex"){
            val x=p[1].toDoubleOrNull();val y=p[2].toDoubleOrNull();val z=p[3].toDoubleOrNull()
            if(x!=null&&y!=null&&z!=null){verts.add(Pt3(x,y,z));cur.add(verts.lastIndex)
                if(cur.size==3){faces.add(cur.toList());cur.clear()}}
        }
        if(faces.size>1_000_000) break
    }
    if(faces.isEmpty()) throw IllegalArgumentException("STL_EMPTY")
    return Mesh3D(verts,faces,name)
}
fun is3dMesh(name:String,head:String):Boolean{
    val n=name.lowercase()
    return n.endsWith(".obj")||n.endsWith(".stl")||head.trimStart().startsWith("solid ")
}
