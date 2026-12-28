package local.cue;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;

/** First free-flight observations only. Step labels are inferred, not MP4 frame numbers.
 * The chronological cutoff is by clip start time (20:00). No holdout values enter the median. */
public final class FitStrength14 {
    private static final class Shot {
        final boolean hold;
        final int pct;
        int n;
        double uy,uu;
        Shot(boolean hold,int pct){this.hold=hold;this.pct=pct;}
        void point(int step,double y){
            double u=(1-pow(1-Strength.LOSS,step))/Strength.LOSS;
            uu+=u*u;uy+=u*y;n++;
        }
        double v(){return uy/uu;}
    }
    public static void main(String[] args)throws Exception{
        Map<Integer,Shot> shots=new TreeMap<>();
        Path input=Paths.get(args.length==0?"tests/speed14.csv":args[0]);
        int trainPoints=0,testPoints=0;
        for(String line:Files.readAllLines(input)){
            if(line.isEmpty()||line.startsWith("shot,"))continue;
            String[] f=line.split(",");
            int id=Integer.parseInt(f[0]),pct=Integer.parseInt(f[2]);
            boolean hold=f[1].equals("holdout");
            Shot s=shots.computeIfAbsent(id,k->new Shot(hold,pct));
            if(s.pct!=pct||s.hold!=hold)throw new AssertionError("Inconsistent shot split");
            s.point(Integer.parseInt(f[3]),Double.parseDouble(f[4]));
            if(hold)testPoints++;else trainPoints++;
        }
        List<Double> ratios=new ArrayList<>();
        int fullTrain=0;
        for(Shot s:shots.values())if(!s.hold){
            if(s.pct==100)fullTrain++;
            else ratios.add(s.v()/s.pct);
        }
        Collections.sort(ratios);
        int size=ratios.size();
        double slope=.5*(ratios.get((size-1)/2)+ratios.get(size/2));
        if(size!=20||fullTrain!=28||testPoints!=175||trainPoints!=399||abs(slope-.324973248898)>1e-8)
            throw new AssertionError("Calibration no longer reproducible");
        double e0=0,e1=0,p0=0,p1=0;
        int n=0,np=0;Strength baseline=new Strength();
        for(Shot s:shots.values())if(s.hold){
            double old=s.pct==100?29.335217081:s.pct*(25.061788688/78);
            double a=abs(s.v()-old),b=abs(s.v()-baseline.speed(s.pct));
            e0+=a;e1+=b;n++;if(s.pct<100){p0+=a;p1+=b;np++;}
        }
        System.out.printf(Locale.ROOT,"Train %d full / %d partial, slope %.12f. Held-out initial speed MAE (%d) %.5f -> %.5f, partial (%d) %.5f -> %.5f px/step%n",fullTrain,size,slope,n,e0/n,e1/n,np,p0/np,p1/np);
        if(n!=24||np!=8||abs(baseline.speed(60)-60*slope)>1e-5||e1>=e0)
            throw new AssertionError("Unexpected strength model or holdout result");
    }
}
