package com.example.apiconector;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Set;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.annotation.processing.SupportedSourceVersion;

import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;

//import org.springframework.stereotype.Component;

import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.FieldSpec;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.TypeName;
import com.squareup.javapoet.TypeSpec;

@SupportedAnnotationTypes("com.example.apiconector.WebClient")
@SupportedSourceVersion(SourceVersion.RELEASE_17)
public class ApiProcessor extends AbstractProcessor {
    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        for (Element element : roundEnv.getElementsAnnotatedWith(WebClient.class)) {
            if (element.getKind() == ElementKind.INTERFACE) {
                generateCode((TypeElement) element);
            }
        }
        return true;
    }

    private void generateCode(TypeElement webClient) {
        var packageName = processingEnv.getElementUtils().getPackageOf(webClient).toString();
        var className = webClient.getSimpleName() + "Impl";
        List<ExecutableElement> metodos = ElementFilter.methodsIn(webClient.getEnclosedElements());
        for (var metodo : metodos) {
            var annotation = metodo.getAnnotation(GetRequest.class);

            var code = CodeBlock.builder()
                .beginControlFlow("try")
                .addStatement("var httpRequest = $T.newBuilder().uri($T.create($S)).GET().build()",
                HttpRequest.class, URI.class, annotation.url())
                .addStatement("var response = httpClient.send(httpRequest, $T.BodyHandlers.ofString())",
                        HttpResponse.class)
                .addStatement("$T.out.println(response.body())",
                        System.class)
                .nextControlFlow("catch ($T e)", InterruptedException.class)
                    .addStatement("e.printStackTrace()")
                    .addStatement("throw new $T(e)", RuntimeException.class)
                .nextControlFlow("catch ($T e)", java.io.IOException.class)
                    .addStatement("e.printStackTrace()")
                    .addStatement("throw new $T(e)", RuntimeException.class)
                .endControlFlow()
                .addStatement("return null")
                .build();
            var returnType = metodo.getReturnType();
            System.out.println("generando: "+className);
            var methodSpec = MethodSpec.methodBuilder(metodo.getSimpleName().toString())
                    .addModifiers(Modifier.PUBLIC)
                    .returns(TypeName.get(returnType))
                    .addCode(code)
                    .build();
            var httpClientField = FieldSpec.builder(HttpClient.class, "httpClient", Modifier.PRIVATE, Modifier.FINAL)
                .initializer("$T.newHttpClient()", HttpClient.class)
                .build();
            var implementation = TypeSpec.classBuilder(className)
                    .addModifiers(Modifier.PUBLIC)
                    //.addAnnotation(Component.class)
                    .addField(httpClientField)
                    .addSuperinterface(ClassName.get(webClient))
                    .addMethod(methodSpec)
                    .build();
            var javaFile = JavaFile.builder(packageName, implementation).build();
            try {
                javaFile.writeTo(processingEnv.getFiler());
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }
}
