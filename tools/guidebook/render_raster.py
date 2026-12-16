"""Orthographic, UV-textured rasterizer with depth testing and alpha cutouts."""
import math
import numpy as np
from PIL import Image,ImageDraw,ImageFilter

def render(faces,path,size=(1200,900),camera=(1,.85,-1.35),shadow=True,padding=.075,crop=True):
 faces=list(faces)
 if not faces:raise ValueError('Cannot render an empty model')
 eye=np.array(camera,dtype=float);eye/=np.linalg.norm(eye)
 right=np.cross([0,1,0],eye);right/=np.linalg.norm(right);up=np.cross(eye,right)
 vertices=np.concatenate([f['v'] for f in faces]);screen=np.stack([vertices@right,-vertices@up],axis=1)
 lo=screen.min(axis=0);hi=screen.max(axis=0);W,H=size
 scale=min(W*(1-2*padding)/max(hi[0]-lo[0],.01),H*(1-2*padding)/max(hi[1]-lo[1],.01))
 shift=np.array([W/2,H/2])-(lo+hi)*scale/2
 color=np.zeros((H,W,4),np.float32);depth=np.full((H,W),-np.inf,np.float32)
 light=np.array([-.35,1,-.65]);light/=np.linalg.norm(light)
 opaque=[];blend=[]
 for f in faces:
  if np.dot(f['n'],eye)<=.00001 and not f.get('double'):continue
  tex=np.asarray(f['texture'],dtype=np.uint8);f={**f,'pixels':tex}
  (blend if np.any((tex[:,:,3]>0)&(tex[:,:,3]<250)) else opaque).append(f)
 for f in opaque+sorted(blend,key=lambda f:float(f['v'].mean(axis=0)@eye)):
  verts=f['v'];p=np.stack([verts@right,-verts@up],axis=1)*scale+shift
  last=2 if f.get('triangle') else 3
  a=p[1]-p[0];b=p[last]-p[0];det=a[0]*b[1]-a[1]*b[0]
  if abs(det)<1e-7:continue
  x0=max(0,math.floor(p[:,0].min()));x1=min(W,math.ceil(p[:,0].max()));y0=max(0,math.floor(p[:,1].min()));y1=min(H,math.ceil(p[:,1].max()))
  if x0>=x1 or y0>=y1:continue
  yy,xx=np.mgrid[y0:y1,x0:x1];dx=xx+.5-p[0,0];dy=yy+.5-p[0,1]
  s=(dx*b[1]-dy*b[0])/det;t=(a[0]*dy-a[1]*dx)/det
  inside=(s>=0)&(s<=1)&(t>=0)&(t<=1)
  if f.get('triangle'):inside &= s+t<=1
  z=verts[0]@eye+s*((verts[1]-verts[0])@eye)+t*((verts[last]-verts[0])@eye)
  uv=f['uv'];u=uv[0,0]+s*(uv[1,0]-uv[0,0])+t*(uv[last,0]-uv[0,0]);v=uv[0,1]+s*(uv[1,1]-uv[0,1])+t*(uv[last,1]-uv[0,1])
  pixels=f['pixels'];tx=np.floor(u).astype(np.int32)%pixels.shape[1];ty=np.floor(v).astype(np.int32)%pixels.shape[0];samples=pixels[ty,tx].astype(np.float32)/255
  mask=inside&(samples[:,:,3]>.02)&(z>=depth[y0:y1,x0:x1]-.00001)
  if not mask.any():continue
  normal=f['n'];illumination=.67+.33*max(0,float(np.dot(normal,light)));samples[:,:,:3]*=illumination
  old=color[y0:y1,x0:x1];alpha=samples[:,:,3:4];out_a=alpha+old[:,:,3:4]*(1-alpha)
  rgb=(samples[:,:,:3]*alpha+old[:,:,:3]*old[:,:,3:4]*(1-alpha))/np.maximum(out_a,1e-8)
  new=np.concatenate([rgb,out_a],axis=2);old[mask]=new[mask];depth[y0:y1,x0:x1][mask]=z[mask]
 image=Image.fromarray(np.clip(color*255,0,255).astype(np.uint8))
 if shadow:
  ground=np.array([[vertices[:,0].min(),vertices[:,1].min(),vertices[:,2].min()],[vertices[:,0].max(),vertices[:,1].min(),vertices[:,2].max()]])
  center=ground.mean(axis=0);sx=float(center@right*scale+shift[0]);sy=float(-center@up*scale+shift[1]);width=min(W*.84,(hi[0]-lo[0])*scale*.8);height=max(12,width*.15)
  layer=Image.new('RGBA',size);d=ImageDraw.Draw(layer);d.ellipse((sx-width/2,sy-height/2,sx+width/2,sy+height/2),fill=(27,43,59,38));layer=layer.filter(ImageFilter.GaussianBlur(float(max(3,width*.025))));layer.alpha_composite(image);image=layer
 if crop:
  bounds=image.getchannel("A").point(lambda n:255 if n>2 else 0).getbbox()
  if bounds:
   margin=16;bounds=(max(0,bounds[0]-margin),max(0,bounds[1]-margin),min(W,bounds[2]+margin),min(H,bounds[3]+margin));image=image.crop(bounds)
 image.save(path,optimize=True)
 return len(opaque)+len(blend)
