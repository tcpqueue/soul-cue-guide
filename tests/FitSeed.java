package local.cue;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;

/** Refit the embedded parameters from accepted observations (reference pixels).
 * Step labels are inferred simulation indices, not video frame numbers. */
public final class FitSeed {
    static final class Point{
        int id,band,step;double y;
        Point(String line){
            String[] a=line.split(",");
            id=Integer.parseInt(a[0]);band=a[1].equals("78")?0:1;
            step=Integer.parseInt(a[2]);y=Double.parseDouble(a[3]);
        }
    }
    static double[] fit(List<Point> data,double q,int exclude){
        double[] a=new double[2],b=new double[2];double yy=0;
        for(Point p:data)if(p.id!=exclude){
            double u=(1-pow(q,p.step))/(1-q);
            a[p.band]+=u*p.y;b[p.band]+=u*u;yy+=p.y*p.y;
        }
        return new double[]{a[0]/b[0],a[1]/b[1],yy-a[0]*a[0]/b[0]-a[1]*a[1]/b[1],q};
    }
    static double[] optimize(List<Point> data,int exclude){
        double[] best=null;
        for(int i=97000;i<=99000;i++){
            double[] f=fit(data,i*.00001,exclude);
            if(best==null||f[2]<best[2])best=f;
        }
        return best;
    }
    public static void main(String[] args)throws Exception{
        List<Point> rows=new ArrayList<>();Set<Integer> full=new TreeSet<>(),partial=new TreeSet<>();
        for(String s:Files.readAllLines(Paths.get("tests/training.csv"))){
            if(s.isEmpty()||s.startsWith("id,"))continue;
            Point p=new Point(s);rows.add(p);(p.band==1?full:partial).add(p.id);
        }
        double[] solution=optimize(rows,-1);
        if(full.size()!=Strength.SEED_FULL||partial.size()!=Strength.SEED_PARTIAL||rows.size()!=Strength.SEED_POINTS||
            abs(solution[0]-Strength.LEGACY_PARTIAL)>1e-7||abs(solution[1]-Strength.FULL)>1e-7||abs(1-solution[3]-Strength.LOSS)>1e-7)
            throw new AssertionError("Model differs from the replay fit");
        double squares=0;int n=0;
        for(int id:full){
            double[] hold=optimize(rows,id);
            for(Point p:rows)if(p.id==id){
                double err=hold[1]*(1-pow(hold[3],p.step))/(1-hold[3])-p.y;
                squares+=err*err;n++;
            }
        }
        System.out.printf(Locale.ROOT,"Seed verified: %d+%d shots, %d positions; retention %.5f, speeds %.6f / %.6f; fit RMSE %.3f, full leave-one-shot-out RMSE %.3f px (%d points)%n",full.size(),partial.size(),rows.size(),solution[3],solution[0],solution[1],sqrt(solution[2]/rows.size()),sqrt(squares/n),n);
    }
}
