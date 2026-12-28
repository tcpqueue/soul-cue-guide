package local.cue;
import java.nio.file.*;
import java.util.*;

/** Frozen pre-shot geometry only. Observed pot flags never enter the solver. */
public final class BoardReplay14 {
    public static void main(String[] args)throws Exception{
        int pos=0,neg=0,miss=0,fp=0,marginal=0;
        Strength model=new Strength();
        for(String row:Files.readAllLines(Paths.get("tests/boards14.csv"))){
            if(row.isEmpty()||row.startsWith("shot,"))continue;
            String[] c=row.split(",",-1);
            Vision.Read r=new Vision.Read();
            r.cue=Integer.parseInt(c[4]);r.target=Integer.parseInt(c[5]);
            r.angle=Double.parseDouble(c[6]);r.normal=Double.parseDouble(c[7]);r.quality=Double.parseDouble(c[8]);
            r.aim=r.cue>=0;
            if(r.aim){
                r.ghost=new Vision.Dot(Double.parseDouble(c[9]),Double.parseDouble(c[10]));
                for(String triple:c[11].split(" ")){
                    String[] z=triple.split("/");
                    Vision.Dot d=new Vision.Dot(Double.parseDouble(z[0]),Double.parseDouble(z[1]));
                    d.group=Integer.parseInt(z[2]);r.balls.add(d);
                }
            }
            Physics.Result p=Physics.solveRun(r,model.speed(Integer.parseInt(c[1]))/Strength.LOSS,null,true);
            int pocket=p==null?-2:p.pocket>=0?p.pocket:p.candidate;
            if(pocket!=Integer.parseInt(c[3]))throw new AssertionError("Changed prediction for board "+c[0]);
            if(p!=null&&p.candidate>=0&&(p.support<2||p.candidateBall<0))throw new AssertionError("Unsupported candidate");
            if(c[2].equals("1")){
                pos++;
                if(pocket<0)miss++;
                else if(new Teams(r,Teams.UNSET,p).message.contains("临界"))marginal++;
            }else{neg++;if(pocket>=0)fp++;}
        }
        System.out.printf(Locale.ROOT,"Known boards: misses %d/%d (marginal hints %d), false positives %d/%d%n",miss,pos,marginal,fp,neg);
        if(pos!=34||neg!=9||miss!=2||fp!=3||marginal!=5)throw new AssertionError("Review changed replay outcome");
    }
}
