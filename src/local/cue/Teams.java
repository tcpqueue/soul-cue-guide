package local.cue;

import static java.lang.Math.*;

/** Player identity is explicit. The active turn is not an identity signal. */
final class Teams {
    static final int NONE=0,SOLID=1,STRIPE=2,EIGHT=3;
    static final int UNSET=0,LEFT=1,RIGHT=2,FIX_SOLID=3,FIX_STRIPE=4;
    static final String[] OPTIONS={"选择我方","我在左侧","我在右侧","我打全色","我打花色"};
    static final String[] NAMES={"待分组","全色","花色","黑八"};
    static final int OUR=0xff54ffba,THEIR=0xffff874a,BLACK=0xffffdf76,UNKNOWN=0xffc4cdd6;
    static int opposite(int group){return group==STRIPE?SOLID:group==SOLID?STRIPE:NONE;}
    private static int hi(int c){return max(c>>16&255,max(c>>8&255,c&255));}
    private static int lo(int c){return min(c>>16&255,min(c>>8&255,c&255));}
    static int classify(int[] col,int stride,int center){
        int dark=0,ring=0,white=0;
        for(int y=-16;y<=16;y++)for(int x=-16;x<=16;x++){
            int rr=x*x+y*y;if(rr>256)continue;
            int c=col[center+y*stride+x],v=hi(c),u=lo(c);
            if(v<60)dark++;
            if(u>90&&v-u<37){white++;if(rr>121)ring++;}
        }
        if(dark>395)return EIGHT;
        // The outer annulus excludes most of the white number label on a solid.
        if(ring>=116&&white>146)return STRIPE;
        if(ring<85&&white<255)return SOLID;
        return NONE;
    }
    private static int bar(int[] argb,int w,int h,Vision.Table t,boolean left){
        int sol=0,str=0;
        for(int i=0;i<8;i++){
            double cx=t.x+(left?-89:493)*t.sx,cy=t.y+(112+30*i)*t.sy;
            int caps=0,dark=0,white=0;
            if(cx<12*t.sx||cx>=w-12*t.sx||cy<12*t.sy||cy>=h-12*t.sy)return NONE;
            for(int y=-10;y<=10;y++)for(int x=-10;x<=10;x++){
                if(x*x+y*y>120)continue;
                int c=argb[(int)round(cy+y*t.sy)*w+(int)round(cx+x*t.sx)],u=lo(c),v=hi(c);
                if(v<50)dark++;
                if(u>88&&v-u<43){white++;if(abs(y)>5)caps++;}
            }
            if(white<33)return NONE;
            if(dark>172){
                if(i==0)return EIGHT;
                return sol==0&&str>0?STRIPE:str==0&&sol>0?SOLID:NONE;
            }
            if(caps>=52)str++;
            else if(caps<47)sol++;
        }
        return NONE;
    }
    static void identify(Vision.Read r,int[] argb,int w,int h,int[] table){
        r.left=bar(argb,w,h,r.table,true);
        r.right=bar(argb,w,h,r.table,false);
        if(r.left==r.right&&r.left!=EIGHT)r.left=r.right=NONE;
        for(int i=0;i<r.balls.size();i++)if(i!=r.cue){
            Vision.Dot d=r.balls.get(i);
            d.group=classify(table,Vision.STR,Vision.at(d.x,d.y));
        }
    }
    static int mine(Vision.Read r,int choice){
        if(choice==FIX_SOLID)return SOLID;
        if(choice==FIX_STRIPE)return STRIPE;
        if(r==null||choice==UNSET)return NONE;
        int own=choice==LEFT?r.left:r.right,other=choice==LEFT?r.right:r.left;
        if(own==EIGHT)return other==EIGHT?EIGHT:opposite(other);
        return own;
    }
    static boolean eightOnly(Vision.Read r,int choice,int mine){
        if(r==null||choice==UNSET)return false;
        if(choice==LEFT)return r.left==EIGHT;
        if(choice==RIGHT)return r.right==EIGHT;
        return (r.left==EIGHT&&r.right==opposite(mine))||(r.right==EIGHT&&r.left==opposite(mine));
    }
    static String label(int choice,Vision.Read r){
        if(choice==UNSET)return "选我方";
        int m=mine(r,choice);
        String prefix=choice==LEFT?"左 · ":choice==RIGHT?"右 · ":"我 · ";
        return prefix+(eightOnly(r,choice,m)?"黑八":m==NONE?"待定":NAMES[m]);
    }
    final Vision.Read r;
    final int group;
    final boolean eight,alert,redPocket;
    final String message;
    int which(int id){return id<0||r==null||id>=r.balls.size()?NONE:r.balls.get(id).group;}
    boolean opponent(int kind){return kind!=NONE&&kind==opposite(group);}
    Teams(Vision.Read r,int choice,Physics.Result p){
        this.r=r;group=mine(r,choice);eight=eightOnly(r,choice,group);
        int first=which(p.first),pot=which(p.pocket>=0?p.ball:p.candidateBall);
        boolean wrong=opponent(first)||(eight&&(first==SOLID||first==STRIPE));
        int opponentPocket=-1;
        boolean eightRisk=first==EIGHT&&!eight&&choice!=UNSET;
        for(int id=0;id<p.pocketByBall.length;id++){
            if(p.pocketByBall[id]==0)continue;
            int groupOfBall=which(id);
            if(opponent(groupOfBall)||(eight&&(groupOfBall==SOLID||groupOfBall==STRIPE)))opponentPocket=p.pocketByBall[id]-1;
            if(groupOfBall==EIGHT&&!eight&&choice!=UNSET)eightRisk=true;
        }
        if(p.candidate>=0){
            if(opponent(pot)||(eight&&(pot==SOLID||pot==STRIPE)))opponentPocket=p.candidate;
            if(pot==EIGHT&&!eight&&choice!=UNSET)eightRisk=true;
        }
        boolean badPocket=opponentPocket>=0;
        redPocket=wrong||badPocket||eightRisk||p.scratch>=0;
        alert=redPocket||p.possibleScratch||p.shortfall;
        int pocket=p.pocket>=0?p.pocket:p.candidate;
        String where=pocket>=0?Physics.NAMES[pocket]+"袋":"";
        boolean marginal=p.candidate>=0||p.pocket>=0&&p.agreement==1;
        String path=where+(marginal?"临界":"");
        String warning=wrong?"首碰对方":eightRisk?(first==EIGHT?"首碰黑八":"防黑八"):
            badPocket?"对方球可能进"+Physics.NAMES[opponentPocket]+"袋":"";
        if(p.shortfall){message="力度不足 · 预计提前停球";return;}
        if(!warning.isEmpty()){
            if(!path.isEmpty()&&!warning.contains(where))warning+=" · "+path;
            else if(marginal&&warning.contains(where))warning+="临界";
            if(p.scratch>=0||p.possibleScratch)warning+=" · 防白球";
            message=warning;
        }else if(pocket>=0){
            String prefix=group==NONE?(first!=NONE?NAMES[first]:p.kind()):first==EIGHT?"黑八":first==group?"我方":p.kind();
            String risk=p.scratch>=0?"防白球落"+Physics.NAMES[p.scratch]+"袋":p.possibleScratch?"防白球落袋":"";
            if(!risk.isEmpty())message=path+" · "+risk;
            else if(marginal)message=prefix+"  "+path;
            else if(group!=NONE&&(pot==NONE||first==NONE))message=where+" · 球色待确认";
            else message=prefix+"  "+p.verdict();
        }else if(p.scratch>=0||p.possibleScratch)message=p.verdict();
        else if((p.first>=0&&first==NONE))message="球色待确认";
        else message=(first==EIGHT?"黑八":group!=NONE&&first==group?"我方":first!=NONE?NAMES[first]:p.kind())+"  "+p.verdict();
    }
}
