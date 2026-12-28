package local.cue;

import java.util.*;
import java.io.*;
import static java.lang.Math.*;

/** Small, bounded online calibration. All residuals and saved angles are in degrees. */
final class Calibration {
    static final int OBJECT=0,CUE=1,RAIL=2,RELAY=3,SEPARATE=4,REBOUND=5,LIMIT=15;
    static final String KEY="angles14";
    static final String[] LABEL={"目标球","白球分离","碰库","接力球","连撞分离","后续碰库"};
    static final double[] MAX={.32,1.40,.15,.35,.45,.15};
    static final double[] STEP={.08,.25,.05,.08,.10,.04};
    static final double[] REJECT={4.5,8,5,6,8,5};
    static final class Curve {
        final int type;
        int seen,used,bad;
        final double[] ring=new double[LIMIT];
        double bias;
        Curve(int kind){type=kind;}
        double robustLoss(double guess){
            double sum=0;
            // Weights depend only on the observed residual. Clipping the loss of
            // each candidate separately hides small improvements near the cutoff.
            double cap=REJECT[type]*.7;
            for(int j=0;j<used;j++)sum+=abs(ring[j]-guess)*cap/max(abs(ring[j]),cap);
            return sum/used;
        }
        void add(double raw){
            if(!Double.isFinite(raw)||abs(raw)>REJECT[type])return;
            if(abs(bias)>.01&&abs(raw-bias)>abs(raw)+.02)bad++;else bad=0;
            if(used==LIMIT){System.arraycopy(ring,1,ring,0,LIMIT-1);used--;}
            ring[used++]=raw;seen++;
            if(used<(type<3?4:6))return;
            if(bad>=3){bias=0;bad=0;used=0;return;}
            double[] a=Arrays.copyOf(ring,used);Arrays.sort(a);
            double median=.5*(a[(used-1)/2]+a[used/2]);
            double target=max(-MAX[type],min(MAX[type],median*.82));
            int agree=0;
            for(double value:a)if(value*target>0)agree++;
            double before=robustLoss(0);
            if(agree*3<used*2||abs(target)<(bias==0?.09:.045)||robustLoss(target)+.04>=before)target=0;
            double next=bias+max(-STEP[type],min(STEP[type],target-bias));
            if(abs(next)<.01)next=0;
            if(target==0||robustLoss(next)<robustLoss(bias)-.008)bias=next;
        }
    }
    static final class Reading {
        final int type,points;
        final boolean trainable;
        final double raw,applied,travel;
        Reading(int type,double raw,double applied,int points,double travel){
            this(type,raw,applied,points,travel,true);
        }
        Reading(int type,double raw,double applied,int points,double travel,boolean trainable){
            this.trainable=trainable;
            this.type=type;this.raw=raw;this.applied=applied;this.points=points;this.travel=travel;
        }
    }
    final Curve[] curves={new Curve(0),new Curve(1),new Curve(2),new Curve(3),new Curve(4),new Curve(5)};
    int shots,kept,updates,measured,revision;
    int chainShots,chainUsed,chainSegments;
    double chainError;
    double totalError,unadjusted;
    int adjusted;
    double adjustedBase,adjustedError;
    String recent="等待第一杆",brief="";
    final String[] log=new String[5];
    double radians(int type){return toRadians(curves[type].bias);}
    boolean finish(List<Reading> data,String why){
        shots++;
        StringBuilder description=new StringBuilder();
        boolean changed=false;int valid=0,accepted=0;
        // Later segments are scored independently. Give at most one median
        // correction per class per stroke, so a break cannot dominate the window.
        for(int k=3;k<6;k++){
            double[] values=new double[data.size()];int size=0;
            for(Reading x:data)if(x.trainable&&x.type==k&&x.points>=3&&Double.isFinite(x.travel)&&x.travel>=48&&abs(x.raw)<=REJECT[k]&&abs(x.applied)<=MAX[k]+.001)
                values[size++]=x.raw;
            if(size>0){
                Arrays.sort(values,0,size);Curve curve=curves[k];double old=curve.bias;
                curve.add((values[(size-1)/2]+values[size/2])*.5);
                changed|=abs(curve.bias-old)>1e-6;
            }
        }
        int late=0;
        for(Reading x:data){
            if(x.type<0||x.type>5||x.type<3&&(accepted&(1<<x.type))!=0||x.points<3||!(x.travel>=(x.type<3?60:48))||!Double.isFinite(x.travel)||!Double.isFinite(x.raw)||!Double.isFinite(x.applied)
              ||abs(x.raw)>REJECT[x.type]||abs(x.applied)>MAX[x.type]+.001)continue;
            accepted|=1<<x.type;
            if(x.type<3){
                Curve c=curves[x.type];double old=c.bias;
                c.add(x.raw);changed|=abs(c.bias-old)>1e-6;
            }else{late++;chainSegments++;chainError+=abs(x.raw-x.applied);}
            double current=abs(x.raw-x.applied);
            totalError+=current;unadjusted+=abs(x.raw);measured++;valid++;
            if(abs(x.applied)>.0001){adjusted++;adjustedBase+=abs(x.raw);adjustedError+=current;}
            if(late>2)continue;
            if(description.length()>0)description.append("，");
            description.append(LABEL[x.type]).append("偏差 ").append(fmt(current)).append("°");
        }
        if(late>0){chainUsed++;if(late>2)description.append("，后续共 ").append(late).append(" 段");}
        if(valid>0){
            kept++;
            if(changed){updates++;revision++;}
            brief=changed?"已校准":"已采样";
            recent=brief+" · "+description;
        }else{
            brief="跳过";recent="跳过 · "+why;
        }
        for(int i=log.length-1;i>0;i--)log[i]=log[i-1];
        log[0]="第 "+shots+" 杆    "+recent;
        return changed;
    }
    static String fmt(double x){return String.format(Locale.ROOT,"%.2f",x);}
    String summary(){
        return "已复盘 "+shots+" 杆    可用 "+kept+" 杆    调整 "+updates+" 次\n连撞及后续碰库  "+chainUsed+" / "+chainShots+" 杆 · "+chainSegments+" 段\n"+recent;
    }
    String detail(){
        StringBuilder text=new StringBuilder(summary());
        text.append("\n\n当前角度修正（按切球或反弹方向镜像）");
        for(int j=0;j<6;j++)text.append("\n").append(LABEL[j]).append("    ").append(fmt(curves[j].bias)).append("°    ").append(curves[j].seen).append(" 杆");
        if(chainSegments>0)text.append("\n后续分段平均角度误差  ").append(fmt(chainError/chainSegments)).append("°");
        if(measured>0)text.append("\n\n已接收的 ").append(measured).append(" 段平均绝对角度误差\n原始模型  ")
            .append(fmt(unadjusted/measured)).append("°    当时预测  ").append(fmt(totalError/measured)).append("°\n仅比较可追踪的分段，不能换算成进球率。");
        if(adjusted>0)text.append("\n\n其中实际用到修正的 ").append(adjusted).append(" 段\n原始模型  ")
            .append(fmt(adjustedBase/adjusted)).append("°    当时预测  ").append(fmt(adjustedError/adjusted)).append("°");
        if(shots>0){text.append("\n\n最近复盘");for(String s:log)if(s!=null)text.append("\n").append(s);}
        return text.toString();
    }
    String encode(){
        try{
            ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream o=new DataOutputStream(b);
            o.writeInt(4);o.writeInt(chainShots);o.writeInt(chainUsed);o.writeInt(chainSegments);o.writeDouble(chainError);o.writeInt(shots);o.writeInt(kept);o.writeInt(updates);o.writeInt(measured);
            o.writeDouble(totalError);o.writeDouble(unadjusted);o.writeUTF(recent);
            o.writeInt(adjusted);o.writeDouble(adjustedBase);o.writeDouble(adjustedError);
            for(Curve c:curves){
                o.writeInt(c.seen);o.writeInt(c.used);o.writeInt(c.bad);o.writeDouble(c.bias);
                for(int i=0;i<c.used;i++)o.writeDouble(c.ring[i]);
            }
            for(String s:log)o.writeUTF(s==null?"":s);
            return Base64.getEncoder().encodeToString(b.toByteArray());
        }catch(IOException ex){throw new IllegalStateException(ex);}
    }
    static Calibration decode(String raw){
        Calibration c=new Calibration();
        if(raw==null||raw.isEmpty()||raw.length()>8192)return c;
        try{
            DataInputStream in=new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(raw)));
            if(in.readInt()!=4)return c;
            c.chainShots=in.readInt();c.chainUsed=in.readInt();c.chainSegments=in.readInt();c.chainError=in.readDouble();
            c.shots=in.readInt();c.kept=in.readInt();c.updates=c.revision=in.readInt();c.measured=in.readInt();
            c.totalError=in.readDouble();c.unadjusted=in.readDouble();c.recent=in.readUTF();
            c.adjusted=in.readInt();c.adjustedBase=in.readDouble();c.adjustedError=in.readDouble();
            if(c.chainUsed<0||c.chainUsed>c.kept||c.chainSegments>c.measured||!Double.isFinite(c.chainError)||c.shots<0||c.shots>100000000||c.kept<0||c.kept>c.shots||c.updates<0||c.updates>c.kept||c.measured<0
               ||c.adjusted<0||c.adjusted>c.measured||!Double.isFinite(c.totalError+c.unadjusted+c.adjustedBase+c.adjustedError))return new Calibration();
            for(Curve a:c.curves){
                a.seen=in.readInt();a.used=in.readInt();a.bad=in.readInt();a.bias=in.readDouble();
                if(a.seen<0||a.seen>c.shots||a.used<0||a.used>min(a.seen,LIMIT)||a.bad<0||a.bad>2||!(abs(a.bias)<=MAX[a.type]))return new Calibration();
                for(int j=0;j<a.used;j++)if(!(abs(a.ring[j]=in.readDouble())<=REJECT[a.type]))return new Calibration();
            }
            for(int i=0;i<c.log.length;i++){String s=in.readUTF();if(!s.isEmpty())c.log[i]=s;}
            if(in.available()!=0)return new Calibration();
            return c;
        }catch(IOException|RuntimeException ex){return new Calibration();}
    }
}
