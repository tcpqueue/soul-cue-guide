package local.cue;

import java.awt.image.BufferedImage;
import java.nio.*;
import java.util.*;
import static local.cue.CapturePlan.*;

public final class FeatureChecks {
    static int checks;
    static void expect(boolean b,String name){
        if(!b)throw new AssertionError(name);
        checks++;
    }
    static Vision.Read read(int n)throws Exception{return Replay.inspect(Replay.load(n));}
    public static void main(String[] args)throws Exception{
        int w=720,h=1600;
        Vision.Table table=new Vision.Table(158,365,1,1);
        CapturePlan off=new CapturePlan(OFF,w,h);
        expect(off.step(table,1)==IGNORE&&off.step(table,34)==IGNORE&&!off.active(),"off");
        CapturePlan full=new CapturePlan(FULL,w,h);
        expect(full.step(null,1)==IGNORE,"no table");
        expect(full.step(table,32)==IGNORE&&full.step(null,66)==IGNORE,"one frame");
        expect(full.step(table,100)==IGNORE&&full.step(table,133)==BEGIN,"two consecutive frames");
        expect(full.step(table,166)==WRITE,"ongoing capture");
        int[] pixels=new int[w*h];
        Random rnd=new Random(31);for(int i=0;i<pixels.length;i++)pixels[i]=rnd.nextInt()|0xff000000;
        int[] edge={0,w-1,(h-1)*w,h*w-1,w*800+3,w*800+715,w*1520+360};
        for(int i:edge)pixels[i]=0xff1284fe;
        ByteBuffer image=allocate(w,h);full.copy(pixels,image);
        expect(image.capacity()==w*h*4&&image.position()==0,"byte size");
        expect(IntBuffer.wrap(pixels).equals(image.asIntBuffer()),"all pixels incl. edges");
        for(int i:edge)expect((image.get(4*i)&255)==254&&(image.get(4*i+2)&255)==18,"BGRA channels");
        expect(full.step(null,200)==IGNORE&&full.step(table,350)==WRITE,"brief interruption");
        for(long t=1000;t<=180000;t+=1000)if(full.step(table,t)!=WRITE)throw new AssertionError("early split");
        expect(full.step(table,180133)==ROLL,"split at three minutes");
        expect(full.step(null,180200)==IGNORE&&full.step(null,181633)==FINISH,"leave table");
        expect(!full.active()&&full.step(null,191633)==IGNORE,"idle");
        expect(full.step(table,193000)==IGNORE&&full.step(table,193030)==BEGIN,"restart");
        expect(full.reset()&&!full.reset(),"stop exactly once");
        CapturePlan crop=new CapturePlan(TABLE,w,h);
        crop.step(table,10);crop.step(table,42);image=allocate(crop.w,crop.h);crop.copy(pixels,image);
        expect(crop.w==512&&crop.h==928,"crop size");
        int left=103,top=307;
        for(int y=0;y<crop.h;y++)for(int x=0;x<crop.w;x++){
            if(pixels[(y+top)*w+left+x]!=image.getInt((y*crop.w+x)*4))throw new AssertionError("crop pixel");
        }
        expect(true,"all crop pixels");
        crop.step(new Vision.Table(8,24,1.25,1.25),100);crop.copy(pixels,image);
        expect(image.getInt(0)==0xff000000,"outside screen is black");
        if(args.length>0){
            Vision.Read r=read(0);Physics.Result p=Physics.solve(r,1);
            expect(r.left==Teams.STRIPE&&r.right==Teams.SOLID,"assigned racks");
            expect(new Teams(r,Teams.LEFT,p).message.contains("我方"),"own");
            expect(new Teams(r,Teams.RIGHT,p).message.contains("首碰对方"),"opponent");
            expect(new Teams(r,Teams.FIX_SOLID,p).redPocket,"wrong pot");
            expect(!new Teams(r,Teams.FIX_STRIPE,p).redPocket,"own pot");
            expect(new Teams(r,Teams.UNSET,p).group==Teams.NONE,"no assumed seat");
            int[] groups=new int[4];
            for(int i=0;i<r.balls.size();i++)if(i!=r.cue)groups[r.balls.get(i).group]++;
            expect(Arrays.equals(groups,new int[]{0,5,7,1}),"first setup");
            for(int i=0;i<r.balls.size();i++)if(r.balls.get(i).group==Teams.SOLID){
                p.pocketByBall[i]=3;
                expect(new Teams(r,Teams.LEFT,p).message.contains("对方球可能进左中袋"),"second pot warning");
                break;
            }
            r=read(217);p=Physics.solve(r,1);
            expect(r.right==Teams.EIGHT&&new Teams(r,Teams.RIGHT,p).eight,"black remaining");
            expect(new Teams(r,Teams.LEFT,p).alert,"early eight");
            r=read(237);
            expect(Teams.mine(r,Teams.RIGHT)==Teams.NONE,"break");
            r=read(359);p=Physics.solve(r,1);
            expect(p.kick&&new Teams(r,Teams.LEFT,p).alert&&!new Teams(r,Teams.RIGHT,p).alert,"bank ownership");
            int unchanged=0;
            for(int i=0;i<2;i++){
                BufferedImage b=Replay.load(i==0?0:345);
                Vision.Read a=Replay.inspect(b);Physics.Result pred=Physics.solve(a,1);
                Teams team=new Teams(a,Teams.RIGHT,pred);
                Vision.Read c=Replay.inspect(Render.paint(b,a,pred,team));
                Physics.Result retry=Physics.solve(c,1);
                if(retry!=null&&team.alert==new Teams(c,Teams.RIGHT,retry).alert)unchanged++;
            }
            expect(unchanged==2,"overlay feedback");
        }
        System.out.println("Passed "+checks+" recording and ownership checks.");
    }
}
