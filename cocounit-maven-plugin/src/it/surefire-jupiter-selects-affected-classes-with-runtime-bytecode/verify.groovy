evaluate(new File(itDirectory, 'steps.groovy'))

checkSelectsAffectedClasses('-DjavaVersion=' + (JAVA_MAJOR == 8 ? '1.8' : String.valueOf(JAVA_MAJOR)))
true
