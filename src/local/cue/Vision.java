package local.cue;

import java.util.ArrayList;
import java.util.Collections;
import static java.lang.Math.*;

/** Frame coordinates are pixel centres. Table coordinates are in reference pixels, relative to the inner rails. */
public final class Vision {
    public static final int W=402,H=812;
    static final int PAD=40, STR=W+2*PAD,N=STR*(H+2*PAD),O=PAD*(STR+1);
    static final int RAD=48;
    static final double[] co=new double[RAD],si=new double[RAD];
    static final int[][] off=new int[26][RAD];
    static {
        for(int i=0;i<RAD;i++){
            co[i]=cos(i*2*PI/RAD);si[i]=sin(i*2*PI/RAD);
            for(int r=0;r<26;r++)off[r][i]=(int)round(r*co[i])+STR*(int)round(r*si[i]);
        }
    }
    public static final class Table{
        public final double x,y,sx,sy;
        public Table(double x,double y,double sx,double sy){this.x=x;this.y=y;this.sx=sx;this.sy=sy;}
    }
    public static final class Dot{
        public double x,y,score,white;
        public int group;
        public double hue,brightness,chroma;
        public Dot(double x,double y){this.x=x;this.y=y;}
        public double dist(Dot p){return hypot(x-p.x,y-p.y);}
    }
    public static final class Read{
        public Table table;
        public final ArrayList<Dot> balls=new ArrayList<>();
        public Dot ghost;
        public int cue=-1,target=-1,left,right,view;
        public double angle,normal,quality,stick,guide;
        public boolean aim;
    }
    private final int[] felt=new int[N], green=new int[N], gray=new int[N], col=new int[N];
    private final int[] fits=new int[N];
    private int[] raw; private int fw,fh;
    private Table table;

    private static boolean rail(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return g>=194 && r>=96 && b>=78 && g-r>44 && g-b>55 && abs(r-b)<53;
    }
    static int edge(int[] a,int start,int end,int min,int dir){
        int best=-1;
        for(int i=start;i<end;i++)if(a[i]>min){min=a[i];best=i;}
        if(best<0)return -1;
        while(best+dir>=start&&best+dir<end&&a[best+dir]>min*.49)best+=dir;
        return best;
    }
    static Table locate(int[] im,int w,int h){
        if(w<260 || h<w)return null;
        int[] cols=new int[w],rows=new int[h];
        for(int y=0;y<h;y+=3){
            for(int x=0;x<w;x++)if(rail(im[y*w+x]))cols[x]++;
        }
        int l=edge(cols,0,w/2,w/12,1),r=edge(cols,w/2,w,w/12,-1);
        int span=r-l-1;
        if(l<0||span<w*.38||span>w*.98)return null;
        for(int y=0;y<h;y++){
            for(int x=l+span/7;x<r-span/7;x+=2)if(rail(im[y*w+x]))rows[y]++;
        }
        int t=edge(rows,0,h/2,span/7,1),b=edge(rows,h/2,h,span/7,-1);
        if(t<0||b<0||abs(b-t-1-span*(double)H/W)>span*.055)return null;
        double sx=(span*1.0/W),sy=(b-t-1.0)/H;
        if(abs(span-W)<=1&&abs(b-t-1-H)<=1){sx=1;sy=1;}
        int hits=0;
        for(int y=t+span/5;y<b-span/5;y+=max(1,span/32)){
            for(int x=l+span/9;x<r-span/9;x+=max(1,span/16)){
                int c=im[x+y*w],g=c>>8&255;
                if(g>85 && g>(c>>16&255)+38 && g>(c&255)+45)hits++;
            }
        }
        return hits<320?null:new Table((l+r-W*sx)/2,(t+b-H*sy)/2,sx,sy);
    }
    void normalize(){
        int[] ix=new int[STR];
        for(int x=0;x<STR;x++)ix[x]=max(0,min(fw-1,(int)round(table.x+(x-PAD)*table.sx)));
        for(int j=0,i=0;j<H+2*PAD;j++){
            int row=fw*max(0,min(fh-1,(int)round(table.y+(j-PAD)*table.sy)));
            for(int x=0;x<STR;x++,i++){
                int c=raw[row+ix[x]],r=c>>16&255,g=c>>8&255,b=c&255;
                green[i]=g; col[i]=c;
                felt[i]=(g>=79 && g-r>=32 && g-b>=36 && r*100>g*32 && b*100>g*27 && abs(r-b)<42)?1:0;
                int lo=min(g,min(r,b)),hi=max(g,max(r,b));
                gray[i]=max(0,lo-122-(hi-lo)/2);
            }
        }
    }
    static int at(double x,double y){return O+(int)round(x)+STR*(int)round(y);}
    static int colorDiff(int a,int b){
        return abs((a&255)-(b&255))+abs((a>>8&255)-(b>>8&255))+abs((a>>16&255)-(b>>16&255));
    }
    int ghostScore(int p){
        int good=0;
        for(int a=0;a<RAD;a+=4)if(gray[p+off[15][a]]>21)good++;
        if(good<5)return 0;
        int score=0;
        for(int a=0;a<RAD;a++){
            int center=gray[p+off[15][a]];
            int outside=gray[p+off[20][a]],inside=gray[p+off[10][a]];
            score+=max(0,min(95,center)-(outside+inside)/2);
        }
        return score;
    }
    Dot ghost(){
        int top=0,best=0;
        for(int y=-8;y<=H+8;y+=2)for(int x=-8,p=O+y*STR+x;x<=W+8;x+=2,p+=2){
            int n=ghostScore(p);
            if(n>top){top=n;best=p;}
        }
        if(top<1550)return null;
        int orig=best;
        for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++){
            int p=orig+j*STR+i,v=ghostScore(p);
            if(v>top){top=v;best=p;}
        }
        if(top<2100)return null;
        Dot g=new Dot(best%STR-PAD,best/STR-PAD);g.score=top/(RAD*90.0);
        for(int n=0;n<2;n++){
            double dx=0,dy=0,count=0;
            for(int a=0;a<RAD;a++){
                double total=0,sum=0;
                for(double r=11.5;r<=18.51;r+=.5){
                    double v=lum(g.x+co[a]*r,g.y+si[a]*r);
                    total+=v;sum+=v*r;
                }
                if(total<205||total>900)continue;
                double err=sum/total-15.0;
                dx+=err*co[a];dy+=err*si[a];count++;
            }
            if(count>20){g.x+=2*dx/count;g.y+=2*dy/count;}
        }
        return g;
    }
    double lum(double x,double y){
        x+=PAD;y+=PAD;
        if(x<0||x>=STR-1||y<0||y>=H+2*PAD-1)return 0;
        int i=(int)x+(int)y*STR;
        double a=x-(int)x,b=y-(int)y;
        return (gray[i]*(1-a)+a*gray[i+1])*(1-b)+(gray[i+STR]*(1-a)+a*gray[i+STR+1])*b;
    }
    int rank(int p,int step){
        int score=0;
        for(int a=0;a<RAD;a+=step){
            int a8=p+off[8][a],a13=p+off[13][a],a18=p+off[18][a],a22=p+off[22][a];
            int outer=green[a22],inner=green[a18];
            int valley= min(90,max(0,outer-inner));
            int contrast=min(170,colorDiff(col[p+off[15][a]],col[a22]));
            score+=valley+contrast/3+felt[a22]*30-felt[a8]*43-felt[a13]*48;
        }
        return score*step/RAD;
    }
    // An overlay ring on the dark pocket used to produce a second black ball.
    static boolean inPocket(double x,double y){
        double u=min(x,W-x),v=min(y,H-y);
        return hypot(u+2,v+2)<24||hypot(u+14,y-H*.5)<24;
    }
    private boolean cancelButton(){
        int red=0,light=0;
        for(int a=0;a<32;a++){
            double theta=a*PI/16;
            int c=col[at(69+23*cos(theta),627+23*sin(theta))];
            int r=c>>16&255,g=c>>8&255,b=c&255;
            if(r>77&&r>g+31&&r>b+25)red++;
        }
        if(red<21)return false;
        for(int i=-12;i<=12;i+=2)for(int sign=-1;sign<=1;sign+=2){
            for(int z=-2;z<=2;z++){
                int c=col[at(69+i,627+sign*i+z)];
                if((c>>16&255)>185&&(c>>8&255)>122&&(c&255)>126){light++;break;}
            }
        }
        return light>=16;
    }
    void balls(Read result){
        boolean cancel=cancelButton();
        ArrayList<Dot> seeds=new ArrayList<>();
        for(int y=7;y<=H-7;y+=3)for(int x=7,p=O+y*STR+7;x<=W-7;x+=3,p+=3){
            if(felt[p]+felt[p-6]+felt[p+6]+felt[p-6*STR]+felt[p+6*STR]>=4)continue;
            int score=rank(p,4);
            if(score<58)continue;
            Dot seed=new Dot(x,y);seed.score=score;seeds.add(seed);
        }
        Collections.sort(seeds,(a,b)->Double.compare(b.score,a.score));
        ArrayList<Dot> done=new ArrayList<>();
        outer: for(Dot d:seeds){
            for(Dot old:done)if(old.dist(d)<(result.ghost!=null && old.dist(result.ghost)<10?14:28))continue outer;
            int base=at(d.x,d.y),best=base,top=0;
            for(int j=-4;j<=4;j++)for(int i=-4;i<=4;i++){
                int p=base+j*STR+i,v=rank(p,1);fits[p]=v;
                if(v>top){top=v;best=p;}
            }
            d.x=best%STR-PAD;d.y=best/STR-PAD;d.score=top;
            if(result.ghost!=null&&inPocket(d.x,d.y)||cancel&&hypot(d.x-69,d.y-627)<40)continue;
            done.add(d);
            if(top<76)continue;
            double ax=0,ay=0,z=0;
            for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++){
                int p=best+j*STR+i;
                int v=abs(best%STR+i-base%STR)<=4 && abs(best/STR+j-base/STR)<=4?fits[p]:rank(p,1);
                double weight=max(0,14+v-top);weight*=weight;
                ax+=weight*i;ay+=weight*j;z+=weight;
            }
            d.x+=ax/z;d.y+=ay/z;
            double total=0,white=0,cream=0;
            for(int j=-14;j<=14;j+=2)for(int i=-14;i<=14;i+=2){
                if(i*i+j*j>208)continue;
                int c=col[best+j*STR+i],r=c>>16&255,g=c>>8&255,b=c&255;
                if(min(r,min(g,b))>118 && max(r,max(g,b))-min(r,min(g,b))<32)white++;
                if(r>220 && g>=145 && b<155 && r-g>20)cream++;
                total++;
            }
            if(cream>total*.10 && d.y>710&&d.y<770&&d.x>95&&d.x<310)continue;
            d.white=white/total;
            if(result.ghost!=null&&d.dist(result.ghost)<10&&d.white<.50)continue;
            result.balls.add(d);
        }
    }
    double wood(double x,double y){
        int a=(int)round(table.x+x*table.sx),b=(int)round(table.y+y*table.sy);
        if(a<0||a>=fw||b<0||b>=fh)return 0;
        int c=raw[a+b*fw],r=c>>16&255,g=c>>8&255,bl=c&255;
        if(r>144&&g>107&&r-bl>24&&r-bl<120&&g-bl>6&&r-g>=1&&r-g<63)return 1;
        return 0;
    }
    double shaft(Dot d,double angle){
        double u=cos(angle),v=sin(angle),vsum=0;
        for(int t=32;t<236;t+=5){
            double x=d.x-t*u,y=d.y-t*v;
            vsum+=wood(x,y)*2+wood(x+v*1.6,y-u*1.6)+wood(x-v*1.6,y+u*1.6);
        }
        return vsum/164;
    }
    void aim(Read r){
        Dot g=r.ghost;if(g==null)return;
        double best=0;
        for(int i=0;i<r.balls.size();i++){
            Dot d=r.balls.get(i);double dist=g.dist(d);
            if(d.white<.29)continue;
            double base=atan2(g.y-d.y,g.x-d.x),angle=base;
            double width=dist<6?PI:min(1.4,5/dist),sw=0;
            for(double e=-width;e<=width+.0001;e+=.009){
                double f=shaft(d,base+e);
                if(f>sw){sw=f;angle=base+e;}
            }
            double u=cos(base),v=sin(base),line=0,n=0;
            for(double t=22;t<dist-19;t+=3){
                double x=d.x+t*u,y=d.y+t*v;
                line+=min(1,lum(x,y)/62);n++;
            }
            line=n>0?line/n:0;
            double val=d.white*.30+sw*.58+line*.53;
            if(sw<.15&&line<.47)continue;
            if(val>best){
                r.cue=i;best=val;r.stick=sw;r.guide=line;
                r.angle=(dist>75||sw<.25)?base:angle;
            }
        }
        if(r.cue<0)return;
        r.quality=best;
        for(int i=r.balls.size()-1;i>=0;i--){
            if(i!=r.cue && (g.dist(r.balls.get(i))<25 || r.balls.get(i).dist(r.balls.get(r.cue))<30)){
                r.balls.remove(i);
                if(i<r.cue)r.cue--;
            }
        }
        double q=0;
        for(int i=0;i<r.balls.size();i++){
            if(i==r.cue)continue;
            Dot d=r.balls.get(i);
            double distance=g.dist(d),normal=atan2(d.y-g.y,d.x-g.x),alignment=cos(normal-r.angle);
            if(abs(distance-36.4)>3.8||alignment<-.05)continue;
            double nx=cos(normal),ny=sin(normal),l=0;
            for(double a=19;a<35;a+=1)l+=min(1,lum(d.x+nx*a,d.y+ny*a)/62);
            double value=5-abs(distance-36.4)+l*.27+alignment;
            if(value>q){
                q=value;r.normal=normal;r.target=i;
            }
        }
        if(r.target>=0){
            Dot d=r.balls.get(r.target);
            double ux=cos(r.normal),uy=sin(r.normal),weighted=0,qty=0;
            // Use the centre of the game's short object-ball stroke to improve angular resolution.
            for(double a=19;a<=44;a+=1){
                double m=0,total=0;
                for(double b=-4;b<=4;b+=.5){
                    double v=lum(d.x+ux*a-uy*b,d.y+uy*a+ux*b);
                    total+=v;m+=v*b;
                }
                if(total>215&&total<920){
                    weighted+=m/total/(a+36.4);qty++;
                }
            }
            if(qty>=4)r.normal+=weighted/qty;
        }
        r.aim=best>.39;
    }
    // Colour fingerprint of a ball's inner patch. Ignore highlights, label and cloth.
    private void signature(Dot d){
        int p=at(d.x,d.y),count=0;
        double a=0,b=0,light=0;
        for(int y=-15;y<=15;y++)for(int x=-15;x<=15;x++){
            if(x*x+y*y>225)continue;
            int c=col[p+y*STR+x],r=c>>16&255,g=c>>8&255,bl=c&255;
            int high=max(r,max(g,bl)),low=min(r,min(g,bl));
            if(high-low<47||high<70)continue;
            a+=2*r-g-bl;b+=1.73205*(g-bl);light+=high;count++;
        }
        d.hue=atan2(b,a);d.brightness=light/max(1,count);d.chroma=count/709.;
    }
    public Read analyze(int[] argb,int w,int h){return analyze(argb,w,h,false);}
    public Read analyze(int[] argb,int w,int h,boolean follow){
        Read r=new Read();
        if(argb==null||w<=0||h<=0||argb.length<w*h)return r;
        table=r.table=locate(argb,w,h);
        if(table==null)return r;
        raw=argb;fw=w;fh=h;
        normalize();r.view=ViewMode.detect(argb,w,h,table,col);r.ghost=ghost();
        if(r.ghost!=null){balls(r);aim(r);}
        else if(follow)balls(r);
        Teams.identify(r,argb,w,h,col);
        if(follow||r.aim)for(Dot d:r.balls)signature(d);
        raw=null;
        return r;
    }
}
