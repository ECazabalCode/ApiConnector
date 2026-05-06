package com.example.apiconector;

import java.io.IOException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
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

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.stereotype.Component;

import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.FieldSpec;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.TypeName;
import com.squareup.javapoet.TypeSpec;

import tools.jackson.databind.ObjectMapper;

@SupportedSourceVersion(SourceVersion.RELEASE_17)
@SupportedAnnotationTypes("com.example.apiconector.WebClient")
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
        List<MethodSpec> methodSpecs = new ArrayList<>();
        for (var metodo : metodos) {
            var annotation = metodo.getAnnotation(GetRequest.class);
            var returnType = metodo.getReturnType();
            var parameters = metodo.getParameters();
            CodeBlock urlWithPathParams = null;
            if(parameters != null && !parameters.isEmpty()) {
                urlWithPathParams = generateUrlWithPathParams(metodo);
            }
            
            var codeBuilder = CodeBlock.builder()
                .beginControlFlow("try")
                .addStatement("var url = resolver.resolveEmbeddedValue($S)", annotation.url());
                    
            if(urlWithPathParams != null) {
                codeBuilder.add(urlWithPathParams);
            }

            var code = codeBuilder
                .addStatement("$T.out.println(url)", System.class)
                .addStatement("var httpRequest = $T.newBuilder().uri($T.create(url)).GET().build()", HttpRequest.class, URI.class)
                .addStatement("var response = httpClient.send(httpRequest, $T.BodyHandlers.ofString())", HttpResponse.class)
                .addStatement("var objectMapper = new $T()", ObjectMapper.class)
                .addStatement("$T.out.println(response.body())", System.class)
                .addStatement("return objectMapper.readValue(response.body(), $T.class)", TypeName.get(returnType))
                .nextControlFlow("catch ($T e)", InterruptedException.class)
                    .addStatement("e.printStackTrace()")
                    .addStatement("throw new $T(e)", RuntimeException.class)
                .nextControlFlow("catch ($T e)", java.io.IOException.class)
                    .addStatement("e.printStackTrace()")
                    .addStatement("throw new $T(e)", RuntimeException.class)
                .endControlFlow()
                .build();

            var methodSpecBuilder = MethodSpec.methodBuilder(metodo.getSimpleName().toString())
                .addModifiers(Modifier.PUBLIC)
                .addAnnotation(Override.class)
                .returns(TypeName.get(returnType))
                .addCode(code);
            if(parameters != null && parameters.size() > 0) {
                parameters.forEach(parameter -> {
                    System.out.println("PARAMETER: " + parameter.getSimpleName() + " - " + parameter.asType());
                    methodSpecBuilder.addParameter(TypeName.get(parameter.asType()), parameter.getSimpleName().toString());
                });
            }
            var methodSpec = methodSpecBuilder.build();
            methodSpecs.add(methodSpec);
        }
        var httpClientField = FieldSpec.builder(HttpClient.class, "httpClient", Modifier.PRIVATE, Modifier.FINAL)
            .initializer("$T.newHttpClient()", HttpClient.class)
            .build();
        var resolver = FieldSpec.builder(ConfigurableBeanFactory.class, "resolver", Modifier.PRIVATE)
            .addAnnotation(Autowired.class)
            .build();
        var implementationBuilder = TypeSpec.classBuilder(className)
            .addModifiers(Modifier.PUBLIC)
            .addAnnotation(Component.class)
            .addField(httpClientField)
            .addField(resolver)
            .addSuperinterface(ClassName.get(webClient));
        implementationBuilder.addMethods(methodSpecs);
        var implementation = implementationBuilder.build();
        System.out.println("Generated class: " + className);
        var javaFile = JavaFile.builder(packageName, implementation).build();
        try {
            javaFile.writeTo(processingEnv.getFiler());
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private CodeBlock generateUrlWithPathParams(ExecutableElement method) {
        var parameters = method.getParameters();
        var pathParams = new ArrayList<String>();
        var pathParamsValue = new ArrayList<String>();
        if(parameters != null && parameters.size() > 0) {
            for(int i = 0; i < parameters.size(); i++) {
                System.out.println("PARAMETER: " + parameters.get(i).getSimpleName() + " - " + parameters.get(i).asType());
                pathParams.add("$L");
                pathParamsValue.add(parameters.get(i).getSimpleName().toString());
            }
        }
        var code = String.join("/", pathParams);
        System.out.println("Generated URL with path params: " + code);
        return CodeBlock.builder()
            .addStatement("url+= \"/\" + "+code, pathParamsValue.toArray())
            .build();
    }
}
