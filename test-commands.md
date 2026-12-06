documentation
new /home/vpc/meriem

show /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup-doc-slides/
show /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup/test/ntexup-examples/src/ntexup/examples/curr/
show /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup/test/ntexup-examples/src/ntexup/simple-presentation-ibtihel/
show /home/vpc/education-world/education/modules/antenna-and-propagation/2024/tbensalah-antenna-and-propagation-course/

pdf /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup-doc-slides/

documentation-pdf

list-templates

build-repo /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup/ntexup-templates/

zip /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup-doc-slides/ -o target/src.zip
ntxb /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup-doc-slides/ -o target/src.ntxb
ntxn /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup-doc-slides/ -o target/src.ntxn
nuts-dev ntexup --dry bundle /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup-doc-slides/
nuts-dev ntexup --dry normalize /home/vpc/xprojects/nuts-world/nuts-productivity/ntexup-doc-slides/

