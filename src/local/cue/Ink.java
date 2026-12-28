package local.cue;

import static java.lang.Math.*;

/** Shared vector overlay used by Android and by the offline replay tests. */
public abstract class Ink {
    public static final int CUE=0xff16faff,OBJ=0xffffe833,NEXT=0xffff66ed,DANGER=0xffff4059,GOOD=0xff33ffbd;
    protected abstract void stroke(double x,double y,double a,double b,int color,float width,boolean dash);
    protected abstract void circle(double x,double y,double radius,int color,float width);
    private void path(double x,double y,double a,double b,int color,float width,boolean dash){
        stroke(x,y,a,b,0x99051d30,width+2.5f,dash);
        stroke(x,y,a,b,color,width,dash);
    }
    private void point(double x,double y,double r,int c,float width){
        circle(x,y,r,0xaa051925,width+2.6f);circle(x,y,r,c,width);
    }
    private void pocket(int n,boolean cue){
        int c=cue?DANGER:GOOD;double x=Physics.PX[n],y=Physics.PY[n];
        point(x,y,24,c,3.6f);
        if(cue){
            path(x-7,y-7,x+7,y+7,c,3,false);path(x+7,y-7,x-7,y+7,c,3,false);
        }else{
            path(x-9,y,x-2,y+7,c,3.5f,false);path(x-2,y+7,x+10,y-7,c,3.5f,false);
        }
    }
    public void render(Physics.Result p){render(p,null);}
    public void render(Physics.Result p,Teams team){
        if(p==null)return;
        if(p.shortfall&&!p.lines.isEmpty()){
            Physics.Segment stop=p.lines.get(0);
            point(stop.ex,stop.ey,7,DANGER,3);
            path(stop.ex-4,stop.ey,stop.ex+4,stop.ey,DANGER,2.6f,false);
        }
        for(int i=p.lines.size()-1;i>=0;i--){
            Physics.Segment s=p.lines.get(i);
            if(s.depth==0)continue; // the game's native white line already covers this part
            int color=s.id==p.cue?CUE:s.id==p.first?OBJ:NEXT;
            double len=hypot(s.ex-s.x,s.ey-s.y);
            if(len<5)continue;
            double ux=(s.ex-s.x)/len,uy=(s.ey-s.y)/len;
            boolean dash=s.depth>(p.kick?2:1);
            float w=dash?2.65f:3.4f;
            double skip=min(len*.3, s.id==p.cue?9:15);
            path(s.x+ux*skip,s.y+uy*skip,s.ex,s.ey,color,w,dash);
            if(len>53){
                double t=min(len-10,max(34,len*.55)),x=s.x+ux*t,y=s.y+uy*t;
                path(x-ux*9-uy*6,y-uy*9+ux*6,x,y,color,w,false);
                path(x-ux*9+uy*6,y-uy*9-ux*6,x,y,color,w,false);
            }
            if(s.event==Physics.WALL||s.event==Physics.HIT)point(s.ex,s.ey,4.8,color,2.2f);
            else if(s.event==Physics.END&&!p.cut)point(s.ex,s.ey,2.6,color,2.5f);
        }
        if(team!=null&&team.r!=null){
            for(int i=0;i<team.r.balls.size();i++){
                if(i==p.cue)continue;
                Vision.Dot d=team.r.balls.get(i);
                double x=d.x,y=d.y+13;
                if(d.group==Teams.EIGHT){
                    point(x,y,3.6,Teams.BLACK,2.5f);
                }else if(team.group!=Teams.NONE&&d.group!=Teams.NONE){
                    if(team.opponent(d.group)||team.eight)path(x-4,y,x+4,y,Teams.THEIR,3.8f,false);
                    else point(x,y,2.2,Teams.OUR,4.0f);
                }
            }
        }
        if(p.pocket<0&&p.candidate>=0){
            double x=Physics.PX[p.candidate],y=Physics.PY[p.candidate];
            for(int i=0;i<8;i++){
                double a=i*PI/4;
                path(x+22*cos(a),y+22*sin(a),x+22*cos(a+.43),y+22*sin(a+.43),0xffffc44a,2.6f,false);
            }
        }
        if(p.pocket>=0){
            if(team!=null&&team.redPocket)point(Physics.PX[p.pocket],Physics.PY[p.pocket],23,Teams.THEIR,3);
            else if(p.agreement==1)point(Physics.PX[p.pocket],Physics.PY[p.pocket],23,0xffffc44a,3);
            else if(team!=null&&(team.group==Teams.NONE||team.which(p.ball)==Teams.NONE||team.which(p.first)==Teams.NONE))
                point(Physics.PX[p.pocket],Physics.PY[p.pocket],23,Teams.UNKNOWN,3);
            else pocket(p.pocket,false);
        }
        if(team!=null)for(int id=0;id<p.pocketByBall.length;id++){
            int n=p.pocketByBall[id]-1;
            if(n<0||n==p.pocket)continue;
            int type=team.which(id);
            int c=team.opponent(type)||type==Teams.EIGHT&&!team.eight?Teams.THEIR:Teams.UNKNOWN;
            point(Physics.PX[n],Physics.PY[n],23,c,3);
        }
        if(p.scratch>=0)pocket(p.scratch,true);
    }
}
