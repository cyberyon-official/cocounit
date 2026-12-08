evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('database')
step(project, 0, 3, 'clean', 'test')

def readme = new File(itDirectory, '../../../README.md').getText('UTF-8')
def sql = readme.split('```sql')[1].split('```')[0]

assert query(new File(project, 'application/.cocounit/cocounit.db'), sql) == ['p.ATest', 'p.BTest']
