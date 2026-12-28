package local.cue;

/** Retain an unchanged aim across projection frames. Never carry it through loss of the native ring. */
public final class Scene {
    private Vision.Read anchor;
    private Physics.Result solution;
    private int version=-1;
    private double previousRun=-1;
    private boolean lastAutomatic;
    private final Calibration calibration;
    public Scene(){this(null);}
    public Scene(Calibration profile){calibration=profile;}
    public static double dist(Vision.Read r,Vision.Dot d,Vision.Read old,Vision.Dot e){
        return Math.hypot(r.table.x+d.x*r.table.sx-old.table.x-e.x*old.table.sx,
                          r.table.y+d.y*r.table.sy-old.table.y-e.y*old.table.sy);
    }
    private boolean same(Vision.Read r){
        if(anchor==null||!r.aim||!anchor.aim||r.left!=anchor.left||r.right!=anchor.right)return false;
        double scale=anchor.table.sx;
        if(Math.abs(r.table.x-anchor.table.x)>2||Math.abs(r.table.y-anchor.table.y)>2||
           Math.abs(r.table.sy-anchor.table.sy)>.004||Math.abs(r.table.sx-anchor.table.sx)>.005)return false;
        if(dist(r,r.ghost,anchor,anchor.ghost)>.32*scale||
           dist(r,r.balls.get(r.cue),anchor,anchor.balls.get(anchor.cue))>2*scale||
           Math.cos(r.angle-anchor.angle)<.99993)return false;
        if((r.target<0)!=(anchor.target<0))return false;
        return r.target<0||dist(r,r.balls.get(r.target),anchor,anchor.balls.get(anchor.target))<2.1*scale;
    }
    public Physics.Result update(Vision.Read r,int level){
        return updateRun(r,Physics.RUN[Math.max(0,Math.min(2,level))],false);
    }
    Physics.Result updateRun(Vision.Read r,double run,boolean automatic){
        if(!r.aim){anchor=null;solution=null;return null;}
        if(!same(r)||solution==null){anchor=r;solution=null;}
        int rev=calibration==null?0:calibration.revision;
        if(solution==null||previousRun!=run||lastAutomatic!=automatic||rev!=version){
            solution=Physics.solveRun(anchor,run,calibration,automatic);previousRun=run;lastAutomatic=automatic;version=rev;
        }
        return solution;
    }
    public Vision.Read board(){return anchor;}
    public Vision.Table table(){return anchor==null?null:anchor.table;}
}
