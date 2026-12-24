import torch,numpy as np
torch.serialization.add_safe_globals([(np.core.multiarray._reconstruct,'numpy._core.multiarray._reconstruct'),np.ndarray,np.dtype,np.dtypes.UInt32DType,np.dtypes.Float32DType,np.dtypes.Float64DType,np.dtypes.Int64DType])
s=torch.load("weights.pth",map_location="cpu",weights_only=True,mmap=True)['state_dict']
if __name__=='__main__':
 for k,v in s.items():
  if k.startswith(('blocks.0.','blocks.7.','final_layer','pos_embed')):print(k,list(v.shape))
