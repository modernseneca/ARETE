package org.arete.discipline;
import java.nio.*;
import java.io.*;
import java.util.*;
/** Native geometry. Validates binary STL; no external model dependencies. */
final class MeshData {
    static final int LIMIT=30*1024*1024, MAX_TRIANGLES=600000;
    final FloatBuffer vertices;
    final int count;
    final boolean imported;
    MeshData(FloatBuffer v,int count,boolean custom) {
        this.vertices=v;
        this.count=count;
        imported=custom;
    }
    static FloatBuffer buffer(int n) {
        return ByteBuffer.allocateDirect(n*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
    static final class Bounds {
        final int count;
        final float[] lo= {
            Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY,Float.POSITIVE_INFINITY
        },hi= {
            Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY,Float.NEGATIVE_INFINITY
        };
        float scale;
        Bounds(int n) {
            count=n;
        }
    }
    static Bounds validate(byte[] b)throws IOException {
        if(b.length<84||b.length>LIMIT)throw new IOException("Use a binary STL smaller than 30 MB");
        ByteBuffer r=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        long n=Integer.toUnsignedLong(r.getInt(80));
        if(n<1||n>MAX_TRIANGLES||84L+50L*n!=b.length)throw new IOException("Invalid binary STL geometry");
        Bounds bounds=new Bounds((int)n);
        for(int i=0;i<n;i++)for(int j=0;j<3;j++)for(int k=0;k<3;k++) {
            float x=r.getFloat(84+i*50+12+j*12+k*4);
            if(!Float.isFinite(x)||Math.abs(x)>1e12f)throw new IOException("Non-finite model coordinate");
            bounds.lo[k]=Math.min(bounds.lo[k],x);
            bounds.hi[k]=Math.max(bounds.hi[k],x);
        }
        bounds.scale=Math.max(bounds.hi[0]-bounds.lo[0],Math.max(bounds.hi[1]-bounds.lo[1],bounds.hi[2]-bounds.lo[2]))/1.8f;
        if(!Float.isFinite(bounds.scale)||bounds.scale<1e-10f)throw new IOException("Empty or degenerate model");
        return bounds;
    }
    static MeshData fromSTL(byte[] b)throws IOException {
        Bounds bounds=validate(b);
        ByteBuffer r=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        FloatBuffer v=buffer(bounds.count*18);
        float[] q=new float[9];
        for(int i=0;i<bounds.count;i++) {
            for(int j=0;j<9;j++) {
                int k=j%3;
                q[j]=(r.getFloat(84+i*50+12+j*4)-(bounds.hi[k]+bounds.lo[k])/2)/bounds.scale;
            }
            float x=q[3]-q[0],y=q[4]-q[1],z=q[5]-q[2],a=q[6]-q[0],c=q[7]-q[1],d=q[8]-q[2];
            float nx=y*d-z*c,ny=z*a-x*d,nz=x*c-y*a,len=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(len>1e-20) {
                nx/=len;
                ny/=len;
                nz/=len;
            }
            else {
                nx=0;
                ny=1;
                nz=0;
            }
            for(int j=0;j<3;j++)v.put(q,j*3,3).put(nx).put(ny).put(nz);
        }
        v.flip();
        return new MeshData(v,bounds.count*3,true);
    }
    static final class Builder {
        final ArrayList<Float> a=new ArrayList<>();
        void tri(float[] u,float[] v,float[] w) {
            float x=v[0]-u[0],y=v[1]-u[1],z=v[2]-u[2],A=w[0]-u[0],B=w[1]-u[1],C=w[2]-u[2];
            float nx=y*C-z*B,ny=z*A-x*C,nz=x*B-y*A,n=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(n<=1e-10f)return;
            for(float[] p:new float[][] {
                u,v,w
            }) {
                for(float f:p)a.add(f);
                a.add(nx/n);
                a.add(ny/n);
                a.add(nz/n);
            }
        }
        void quad(float[] a,float[] b,float[] c,float[] d) {
            tri(a,b,c);
            tri(a,c,d);
        }
        void box(float x,float y,float z,float w,float h,float d) {
            float L=x-w/2,R=x+w/2,B=y-h/2,T=y+h/2,F=z+d/2,K=z-d/2;
            float[] lbf= {
                L,B,F
            },rbf= {
                R,B,F
            },rtf= {
                R,T,F
            },ltf= {
                L,T,F
            },lbk= {
                L,B,K
            },rbk= {
                R,B,K
            },rtk= {
                R,T,K
            },ltk= {
                L,T,K
            };
            quad(lbf,rbf,rtf,ltf);
            quad(rbk,lbk,ltk,rtk);
            quad(rbf,rbk,rtk,rtf);
            quad(lbk,lbf,ltf,ltk);
            quad(ltf,rtf,rtk,ltk);
            quad(lbk,rbk,rbf,lbf);
        }
        float[] shaftPoint(float x,float z,float y,float r,int j,int n,float flute) {
            double t=2*Math.PI*j/n;
            float rad=(float)(r*(1-flute*(.5+.5*Math.cos(t*20))));
            return new float[] {
                x+rad*(float)Math.cos(t),y,z+rad*(float)Math.sin(t)
            };
        }
        void shaft(float x,float z,float y0,float y1,float r0,float r1,float flute) {
            int n=120;
            for(int j=0;j<n;j++)quad(shaftPoint(x,z,y0,r0,j,n,flute),shaftPoint(x,z,y1,r1,j,n,flute),shaftPoint(x,z,y1,r1,j+1,n,flute),shaftPoint(x,z,y0,r0,j+1,n,flute));
        }
        void roof(float y,float w,float h,float d) {
            float L=-w/2,R=w/2,F=d/2,B=-d/2;
            float[] lf= {
                L,y,F
            },rf= {
                R,y,F
            },af= {
                0,y+h,F
            },lb= {
                L,y,B
            },rb= {
                R,y,B
            },ab= {
                0,y+h,B
            };
            tri(lf,rf,af);
            tri(rb,lb,ab);
            quad(lf,af,ab,lb);
            quad(af,rf,rb,ab);
            quad(lb,rb,rf,lf);
        }
        MeshData mesh() {
            FloatBuffer f=buffer(a.size());
            for(float x:a)f.put(x);
            f.flip();
            return new MeshData(f,a.size()/6,false);
        }
    }
    static MeshData portico() {
        Builder b=new Builder();
        b.box(0,-.82f,0,1.84f,.10f,1.13f);
        b.box(0,-.73f,0,1.72f,.08f,1.02f);
        b.box(0,-.65f,0,1.60f,.08f,.91f);
        for(float x:new float[] {
            -.63f,-.21f,.21f,.63f
        })for(float z:new float[] {
            -.31f,.31f
        }) {
            b.shaft(x,z,-.61f,.34f,.105f,.086f,.20f);
            b.shaft(x,z,.33f,.39f,.088f,.12f,0);
            b.box(x,.42f,z,.25f,.065f,.25f);
        }
        b.box(0,.49f,0,1.67f,.085f,.92f);
        b.box(0,.56f,0,1.73f,.065f,1f);
        for(int i=0;i<13;i++)for(float z:new float[] {
            -.507f,.507f
        })b.box(-.75f+i*.125f,.55f,z,.034f,.051f,.022f);
        b.roof(.59f,1.71f,.33f,.91f);
        b.roof(.625f,1.82f,.34f,1.01f);
        return b.mesh();
    }
}
