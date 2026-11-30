"""Class dependency closure for PoolingContainer, Core KTX and LiveData Core.
Uses actual shipped bytecode, not source search or modeled AndroidX behavior.
The full application/DEX reference audit is separate.
"""
from pathlib import Path
import os, subprocess, zipfile
r=Path(__file__).resolve().parents[1]
x=r/'libs/androidx/x'; jars=sorted(x.glob('*/classes.jar'))+sorted((r/'libs/androidx/jar').glob('*.jar'))
platform=r/'sdk/android-36/android.jar'
classes=set()
for jar in jars:
    with zipfile.ZipFile(jar) as z: classes.update(n[:-6].replace('/','.') for n in z.namelist() if n.endswith('.class'))
required=['androidx.core.view.ViewKt','androidx.core.view.ViewGroupKt','kotlin.jvm.internal.Intrinsics','kotlin.collections.CollectionsKt','kotlin.sequences.Sequence','kotlin.Unit','kotlin.Metadata','androidx.lifecycle.LiveData','androidx.lifecycle.Observer','androidx.arch.core.executor.ArchTaskExecutor','androidx.arch.core.internal.SafeIterableMap']
assert all(c in classes for c in required), [c for c in required if c not in classes]
inputs=[x/'customview-poolingcontainer-1.0.0/classes.jar',x/'core-ktx-1.7.0/classes.jar',x/'lifecycle-livedata-core-2.3.1/classes.jar']
command=['jdeps','--multi-release','base','--ignore-missing-deps','--class-path',os.pathsep.join(map(str,jars+[platform])),'-verbose:class']+list(map(str,inputs))
result=subprocess.check_output(command,text=True)
missing=[s for s in result.splitlines() if 'not found' in s]
assert not missing, '\n'.join(missing)
# Negative control: the audit must find both KTX extension owners when KTX is absent.
without=[p for p in jars if 'core-ktx' not in str(p)]
negative=subprocess.check_output(['jdeps','--multi-release','base','--ignore-missing-deps','--class-path',os.pathsep.join(map(str,without+[platform])),'-verbose:class',str(inputs[0])],text=True)
assert any('ViewKt' in s and 'not found' in s for s in negative.splitlines())
assert any('ViewGroupKt' in s and 'not found' in s for s in negative.splitlines())
print('Real PoolingContainer/Core KTX/LiveData Core class closure PASS; omitted KTX negative control PASS')
