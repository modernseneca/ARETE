package org.arete.discipline;
import android.content.Context;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.view.*;
import java.io.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;
/** OpenGL ES 2.0, actual 3D geometry; render only on request, never changes its measured size. */
final class SculptureView extends GLSurfaceView {
    private final Scene scene;
    private float lastX,lastY;
    SculptureView(Context c,boolean museumOnly,Runnable unavailable) {
        super(c);
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8,8,8,8,16,0);
        setPreserveEGLContextOnPause(true);
        scene=new Scene(c.getApplicationContext(),museumOnly,Visuals.themeOf(c).dark,()->post(unavailable));
        setRenderer(scene);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        setFocusable(true);
        setContentDescription("Interactive marble sculpture. Drag horizontally and vertically to rotate.");
    }
    static void validate(byte[] bytes)throws IOException {
        MeshData.validate(bytes);
    }
    void reset() {
        scene.yaw=-.38f;
        scene.pitch=.16f;
        requestRender();
    }
    void axis() {
        scene.flip=!scene.flip;
        requestRender();
    }
    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:lastX=e.getX();
            lastY=e.getY();
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
            case MotionEvent.ACTION_MOVE:float density=getResources().getDisplayMetrics().density;
            scene.yaw+=(e.getX()-lastX)*.009f/density;
            scene.pitch=Math.max(-1.25f,Math.min(1.25f,scene.pitch+(e.getY()-lastY)*.009f/density));
            lastX=e.getX();
            lastY=e.getY();
            requestRender();
            return true;
            case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:getParent().requestDisallowInterceptTouchEvent(false);
            performClick();
            return true;
            default:return true;
        }
    }
    @Override public boolean performClick() {
        super.performClick();
        return true;
    }
    @Override public boolean onKeyDown(int k,KeyEvent e) {
        switch(k) {
            case KeyEvent.KEYCODE_DPAD_LEFT:scene.yaw-=.12f;
            break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:scene.yaw+=.12f;
            break;
            case KeyEvent.KEYCODE_DPAD_UP:scene.pitch=Math.min(1.25f,scene.pitch+.1f);
            break;
            case KeyEvent.KEYCODE_DPAD_DOWN:scene.pitch=Math.max(-1.25f,scene.pitch-.1f);
            break;
            default:return super.onKeyDown(k,e);
        }
        requestRender();
        return true;
    }
    private static final class Scene implements GLSurfaceView.Renderer {
        final Context c;
        final boolean museumOnly,dark;
        final Runnable unavailable;
        volatile float yaw=-.38f,pitch=.16f;
        volatile boolean flip=false;
        boolean imported,museum;
        int program,vbo,count;
        float aspect=1;
        Scene(Context c,boolean museumOnly,boolean dark,Runnable unavailable) {
            this.c=c;
            this.museumOnly=museumOnly;
            this.dark=dark;
            this.unavailable=unavailable;
        }
        static final String VERT="attribute vec3 p; attribute vec3 n; uniform float yaw,pitch,aspect,up,zoom; varying vec3 N; varying vec3 P; vec3 rot(vec3 a){if(up>0.5)a=vec3(a.x,a.z,-a.y); float cc=cos(yaw),ss=sin(yaw);a=vec3(cc*a.x+ss*a.z,a.y,-ss*a.x+cc*a.z);cc=cos(pitch);ss=sin(pitch);return vec3(a.x,cc*a.y-ss*a.z,ss*a.y+cc*a.z);} void main(){P=rot(p);N=rot(n);float d=3.4-P.z;float fit=min(1.,aspect);gl_Position=vec4(P.x*zoom*fit/aspect,P.y*zoom*fit,(d-2.8)*0.7,d);}";
        static final String FRAG="precision mediump float; varying vec3 N; varying vec3 P; void main(){vec3 n=normalize(N);float key=max(dot(n,normalize(vec3(-.7,.9,1.4))),0.);float rim=pow(max(0.,1.-abs(n.z)),3.);float bounce=max(dot(n,normalize(vec3(.8,-.4,.2))),0.);float detail=.022*sin(P.x*33.+P.y*13.);vec3 col=vec3(.40,.48,.54)+key*vec3(.54,.49,.42)+rim*vec3(.12,.14,.16)+bounce*vec3(.08,.10,.12)+detail;gl_FragColor=vec4(col,1.);}";
        int shader(int type,String src) {
            int s=GLES20.glCreateShader(type);
            GLES20.glShaderSource(s,src);
            GLES20.glCompileShader(s);
            int[] ok= {
                0
            };
            GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,ok,0);
            if(ok[0]==0) {
                GLES20.glDeleteShader(s);
                return 0;
            }
            return s;
        }
        MeshData load() {
            File f=new File(c.getFilesDir(),"sculpture.stl");
            museum=museumOnly||!f.exists();
            try(InputStream in=museum?c.getAssets().open("marcus.stl"):new FileInputStream(f)) {
                return MeshData.fromSTL(EpubBook.read(in,MeshData.LIMIT));
            }
            catch(Exception e) {
                museum=false;
                return museumOnly?null:MeshData.portico();
            }
        }
        @Override public void onSurfaceCreated(GL10 gl,EGLConfig cfg) {
            program=0;
            count=0;
            if(dark)GLES20.glClearColor(.20f,.19f,.17f,1);
            else GLES20.glClearColor(.90f,.93f,.93f,1);
            GLES20.glEnable(GLES20.GL_DEPTH_TEST);
            int v=shader(GLES20.GL_VERTEX_SHADER,VERT),f=shader(GLES20.GL_FRAGMENT_SHADER,FRAG);
            if(v==0||f==0) {
                if(museumOnly)unavailable.run();
                return;
            }
            int p=GLES20.glCreateProgram();
            GLES20.glAttachShader(p,v);
            GLES20.glAttachShader(p,f);
            GLES20.glLinkProgram(p);
            GLES20.glDeleteShader(v);
            GLES20.glDeleteShader(f);
            int[] linked= {
                0
            };
            GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,linked,0);
            if(linked[0]==0) {
                GLES20.glDeleteProgram(p);
                if(museumOnly)unavailable.run();
                return;
            }
            program=p;
            GLES20.glUseProgram(program);
            MeshData mesh=load();
            if(mesh==null) {
                unavailable.run();
                return;
            }
            imported=mesh.imported;
            count=mesh.count;
            int[] ids= {
                0
            };
            GLES20.glGenBuffers(1,ids,0);
            vbo=ids[0];
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER,vbo);
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER,mesh.vertices.remaining()*4,mesh.vertices,GLES20.GL_STATIC_DRAW);
            if(GLES20.glGetError()!=GLES20.GL_NO_ERROR) {
                if(museumOnly) {
                    count=0;
                    unavailable.run();
                    return;
                }
                MeshData fallback=MeshData.portico();
                imported=false;
                museum=false;
                count=fallback.count;
                GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER,fallback.vertices.remaining()*4,fallback.vertices,GLES20.GL_STATIC_DRAW);
            }
            int pos=GLES20.glGetAttribLocation(program,"p"),norm=GLES20.glGetAttribLocation(program,"n");
            GLES20.glEnableVertexAttribArray(pos);
            GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,24,0);
            GLES20.glEnableVertexAttribArray(norm);
            GLES20.glVertexAttribPointer(norm,3,GLES20.GL_FLOAT,false,24,12);
        }
        @Override public void onSurfaceChanged(GL10 gl,int w,int h) {
            aspect=Math.max(.1f,w/(float)Math.max(1,h));
            GLES20.glViewport(0,0,w,h);
        }
        void uniform(String n,float value) {
            GLES20.glUniform1f(GLES20.glGetUniformLocation(program,n),value);
        }
        @Override public void onDrawFrame(GL10 gl) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
            if(program==0||count==0)return;
            GLES20.glUseProgram(program);
            uniform("yaw",yaw);
            uniform("pitch",pitch);
            uniform("aspect",aspect);
            // The bundled scan is already Y-up. Imported files keep the Z-up default.
            uniform("up",((imported&&!museum)^flip)?1:0);
            uniform("zoom",museum?3.0f:2.55f);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,count);
        }
    }
}
