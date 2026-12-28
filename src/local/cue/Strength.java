package local.cue;

import java.io.*;
import java.util.*;
import static java.lang.Math.*;

/** Estimate velocity in reference-table pixels per simulation step. Not game-internal units. */
final class Strength {
    // 2026-12-28 replay fit. Reproduce from tests/training.csv with FitSeed.
    static final double LOSS=.02098, FULL=29.335217081, LEGACY_PARTIAL=25.061788688;
    static final double SLOPE=.324973248898, PARTIAL=78*SLOPE;
    static final int SEED_FULL=17,SEED_PARTIAL=1,SEED_POINTS=94;
    static final int[] X={0,20,40,60,80,90,100};
    static final int WINDOW=13;
    static final String KEY="strength14";
    final double[] scale=new double[X.length];
    final int[] count=new int[X.length],used=new int[X.length],worse=new int[X.length];
    final double[][] samples=new double[X.length][WINDOW];
    int shots,kept,updates,lastPct,lastHz,lastPoints;
    double error,rawError;
    String recent="等待左侧拉杆";
    Strength(){Arrays.fill(scale,1);}
    // Middle range retrained using 20 non-saturated shots, separate from the 24 held-out shots.
    static double base(double p){return p<=80?p*SLOPE:80*SLOPE+(p-80)*(FULL-80*SLOPE)/20;}
    double at(int i){return base(X[i])*scale[i];}
    double speed(int pct){
        int p=max(0,min(100,pct)),i=1;
        while(p>X[i])i++;
        return at(i-1)+(at(i)-at(i-1))*(p-X[i-1])/(X[i]-X[i-1]);
    }
    static int bin(int p){
        int i=1;while(i<X.length-1&&2*p>X[i]+X[i+1])i++;return i;
    }
    static String fmt(double d){return String.format(Locale.ROOT,"%.2f",d);}
    void finish(int p,double velocity){
        if(p<1||p>100)return;
        shots++;lastPct=p;
        double v=base(p),prediction=speed(p);
        if(!Double.isFinite(velocity)||velocity<v*.60||velocity>v*1.40){
            recent=p+"% · 首碰前测速不可靠，跳过";return;
        }
        kept++;rawError+=abs(v-velocity);error+=abs(prediction-velocity);
        int i=bin(p);double old=scale[i];
        count[i]++;
        if(used[i]==WINDOW){System.arraycopy(samples[i],1,samples[i],0,WINDOW-1);used[i]--;}
        samples[i][used[i]++]=velocity/v;
        worse[i]=abs(prediction-velocity)>abs(v-velocity)+.10?worse[i]+1:0;
        if(worse[i]>=3){
            // A node may only return as far as the adjacent nodes permit.
            set(i,1);used[i]=0;worse[i]=0;
        }else if(used[i]>=5){
            double[] a=Arrays.copyOf(samples[i],used[i]);Arrays.sort(a);
            double median=(a[(a.length-1)/2]+a[a.length/2])*.5;
            double delta=median-old;
            int agree=0;for(double val:a)if((val-old)*delta>0)agree++;
            if(agree*3>=2*a.length&&abs(delta)>.012){
                double step=max(-.02,min(.02,delta*.70));
                set(i,old+step);
            }
        }
        boolean changed=abs(scale[i]-old)>.00001;
        if(changed)updates++;
        recent=p+"% · 初速预估 "+fmt(prediction)+"，实测拟合 "+fmt(velocity)+(changed?" · 已调整":" · 已采样");
    }
    private void set(int i,double factor){
        double lo=max(.92,(at(i-1)+.03)/base(X[i]));
        double hi=i==X.length-1?1.08:min(1.08,(at(i+1)-.03)/base(X[i]));
        scale[i]=max(lo,min(hi,factor));
    }
    String summary(){return "新曲线 · 本机新增 "+kept+" 杆 · 调整 "+updates+" 次\n"+recent+(lastHz==0?"":"\n上次测速窗口  "+lastHz+" 帧/秒 · "+lastPoints+" 个有效位置");}
    String detail(){
        StringBuilder s=new StringBuilder("左侧力度条 · 本机学习\n").append(summary())
            .append("\n\n原始 18 杆确定衰减与满力。新训练组 48 杆中，20 杆用于重拟合中等力度。另 24 杆用于验证。40% 以下仍为推算。")
            .append("\n\n当前初速（台面像素／模拟步）及本机样本");
        for(int j=1;j<X.length;j++)s.append("\n").append(X[j]).append("%    ").append(fmt(at(j))).append("    ").append(count[j]).append(" 杆");
        if(kept>0)s.append("\n\n已采纳的初速平均绝对误差\n初始曲线  ").append(fmt(rawError/kept)).append("    当时预测  ").append(fmt(error/kept));
        return s.append("\n\n仅用实拉后白球首次碰撞前的清晰轨迹。每档至少 5 杆才可调整。未采到的力度按邻近值估算。").toString();
    }
    String encode(){
        try{
            ByteArrayOutputStream buf=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(buf);
            out.writeInt(1);out.writeInt(shots);out.writeInt(kept);out.writeInt(updates);out.writeInt(lastPct);out.writeInt(lastHz);out.writeInt(lastPoints);
            out.writeDouble(rawError);out.writeDouble(error);out.writeUTF(recent);
            for(int j=1;j<X.length;j++){
                out.writeDouble(scale[j]);out.writeInt(count[j]);out.writeInt(used[j]);out.writeInt(worse[j]);
                for(int k=0;k<used[j];k++)out.writeDouble(samples[j][k]);
            }
            return Base64.getEncoder().encodeToString(buf.toByteArray());
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    static Strength decode(String raw){
        if(raw==null||raw.isEmpty()||raw.length()>8192)return new Strength();
        try{
            DataInputStream in=new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(raw)));
            if(in.readInt()!=1)return new Strength();
            Strength a=new Strength();a.shots=in.readInt();a.kept=in.readInt();a.updates=in.readInt();a.lastPct=in.readInt();a.lastHz=in.readInt();a.lastPoints=in.readInt();
            a.rawError=in.readDouble();a.error=in.readDouble();a.recent=in.readUTF();
            if(a.shots<0||a.shots>100000000||a.kept<0||a.kept>a.shots||a.updates<0||a.updates>a.kept
                ||a.lastHz<0||a.lastHz>240||a.lastPoints<0||a.lastPoints>32||a.lastPct<0||a.lastPct>100||!Double.isFinite(a.rawError+a.error))return new Strength();
            int n=0;
            for(int j=1;j<X.length;j++){
                a.scale[j]=in.readDouble();a.count[j]=in.readInt();a.used[j]=in.readInt();a.worse[j]=in.readInt();
                if(!(a.scale[j]>=.92&&a.scale[j]<=1.08&&a.at(j)>a.at(j-1))||a.count[j]<0||a.count[j]>a.kept
                    ||a.used[j]<0||a.used[j]>min(WINDOW,a.count[j])||a.worse[j]<0||a.worse[j]>2)return new Strength();
                n+=a.count[j];
                for(int k=0;k<a.used[j];k++){
                    double z=a.samples[j][k]=in.readDouble();if(!(z>=.59999&&z<=1.40001))return new Strength();
                }
            }
            return n==a.kept&&in.available()==0?a:new Strength();
        }catch(IOException|RuntimeException e){return new Strength();}
    }
}
